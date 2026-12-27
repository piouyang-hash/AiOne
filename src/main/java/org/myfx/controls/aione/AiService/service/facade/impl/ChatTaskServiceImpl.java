package org.myfx.controls.aione.AiService.service.facade.impl;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.aiClient.tracking.StreamFlowController;
import org.myfx.controls.aione.AiService.common.ai_chat_db.ChatRoleEnum;
import org.myfx.controls.aione.AiService.dto.AiChatDTO;
import org.myfx.controls.aione.AiService.dto.RegenerateChatDTO;
import org.myfx.controls.aione.AiService.dto.redis.AiChatQueueTask;
import org.myfx.controls.aione.AiService.entity.ai_chat_db.AiChatMessage;
import org.myfx.controls.aione.AiService.entity.ai_chat_db.AiChatSession;
import org.myfx.controls.aione.AiService.service.base.ai_chat_db.AiChatMessageService;
import org.myfx.controls.aione.AiService.service.base.ai_chat_db.AiChatSessionService;
import org.myfx.controls.aione.AiService.service.facade.ChatTaskService;
import org.myfx.controls.aione.AiService.service.facade.FluxChatService;
import org.myfx.controls.aione.AiService.test.QueueTestHooks;
import org.myfx.controls.aione.ServiceCommon.exception.BusinessException;
import org.myfx.controls.aione.ServiceCommon.utils.SnowflakeGenerator;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AI聊天任务服务实现类（单体内存队列版）。
 * <p>
 * 队列、消费者状态、取消信号全部在当前 JVM 内维护：
 * 每个会话一个 {@link SessionQueueState}，同一会话严格串行消费（FIFO），
 * 不再使用 Redis List 队列和 Redisson 分布式锁，彻底去掉“内存状态 + 分布式锁”的混用。
 */
@Service
@Slf4j
public class ChatTaskServiceImpl implements ChatTaskService {

    /**
     * 每个会话的内存队列与消费状态，key=userId:sessionUuid。
     */
    private static final ConcurrentHashMap<String, SessionQueueState> SESSION_STATES = new ConcurrentHashMap<>();

    /**
     * 排队期间已被后续普通用户消息顶掉的任务，启动后最多放行的内容句数。
     * 复用取消收尾预算；如需调整“两句话/三句话”的规则，修改这个常量即可。
     */
    private static final int SUPERSEDED_TASK_MAX_SENTENCES = StreamFlowController.POST_CANCEL_CHUNKS;

    private static final class SessionQueueState {
        // 以下字段全部由 synchronized (this) 保护
        private final ArrayDeque<AiChatQueueTask> tasks = new ArrayDeque<>();
        private boolean draining = false;
        private String currentTaskKey;
        private Sinks.Empty<Void> currentCancelSink;
        /** 本会话最新一条普通用户消息对应的 taskId，用于判断排队任务是否已被顶掉 */
        private String latestUserTaskId;
    }

    @Resource
    private FluxChatService fluxChatService;

    @Resource
    private AiChatSessionService aiChatSessionService;

    @Resource
    private AiChatMessageService aiChatMessageService;

    @Override
    public void addAiChatTaskToQueue(AiChatDTO aiChatDTO) {
        String sessionUuid = aiChatDTO.getSessionUuid();
        String taskId = aiChatDTO.getTaskId();
        String message = aiChatDTO.getMessage();
        Integer roleId = aiChatDTO.getRoleId();
        Integer userId = aiChatDTO.getUserId();
        Long userSendTimestamp = aiChatDTO.getUserSendTimestamp();
        String userSessionKey = String.format("%d:%s", userId, sessionUuid);
        Long userMessageId = aiChatDTO.getUserMessageId();
        boolean isActiveMessage = Boolean.TRUE.equals(aiChatDTO.getIsActiveMessage());

        log.info("========================================");
        log.info("【外部入口】收到新消息 → userId:{} session:{} taskId:{}", userId, sessionUuid, taskId);
        log.info("【外部入口】消息内容:{}", message);

        if (roleId == null) roleId = 1;

        AiChatQueueTask task = new AiChatQueueTask();
        task.setTaskId(taskId);
        task.setMessage(message);
        task.setRoleId(roleId);
        task.setUserSendTimestamp(userSendTimestamp);
        task.setUserMessageId(userMessageId);
        task.setIsActiveMessage(isActiveMessage);
        task.setRegenerate(Boolean.TRUE.equals(aiChatDTO.getRegenerate()));
        task.setRegenerateAssistantMessageId(aiChatDTO.getRegenerateAssistantMessageId());
        task.setRegenerateParentMsgId(aiChatDTO.getRegenerateParentMsgId());

        SessionQueueState state = SESSION_STATES.computeIfAbsent(userSessionKey, key -> new SessionQueueState());

        // 用户消息仍然抢占当前任务；主动消息不打断用户正在生成的回复，只排队等待
        if (isActiveMessage) {
            log.info("【队列调度】主动消息不取消当前任务，直接排队 → {}", userSessionKey);
        } else {
            cancelCurrentTask(state);
        }

        boolean startDrain;
        synchronized (state) {
            // 普通用户消息更新“最新任务”标记；主动消息和重新生成不参与抢占判断
            if (!isActiveMessage && !Boolean.TRUE.equals(task.getRegenerate())) {
                state.latestUserTaskId = taskId;
            }
            state.tasks.offer(task);
            log.info("【入队成功】任务已加入内存队列 taskId:{}，当前排队数:{}", taskId, state.tasks.size());
            startDrain = !state.draining;
            if (startDrain) {
                state.draining = true;
            }
        }

        if (startDrain) {
            log.info("【队列调度】消费者未运行，启动会话消费者 → {}", userSessionKey);
            drainNext(state, userId, sessionUuid);
        } else {
            log.info("【队列调度】当前已有消费者在运行，新任务已入队并标记唤醒 → {}", userSessionKey);
        }
    }

    @Override
    public String addRegenerateTaskToQueue(RegenerateChatDTO dto, Integer userId) {
        if (dto == null || !StringUtils.hasText(dto.getSessionUuid())) {
            throw new BusinessException(400, "会话UUID不能为空");
        }
        if (!StringUtils.hasText(dto.getAssistantMessageId())) {
            throw new BusinessException(400, "AI消息ID不能为空");
        }
        if (userId == null || userId <= 0) {
            throw new BusinessException(401, "用户未登录");
        }

        Long assistantMessageId;
        try {
            assistantMessageId = Long.valueOf(dto.getAssistantMessageId().trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(400, "AI消息ID格式错误");
        }

        String sessionUuid = dto.getSessionUuid().trim();
        Long sessionId = aiChatSessionService.getSessionIdByUUID(sessionUuid, userId);
        if (sessionId == null) {
            throw new BusinessException(404, "会话不存在或无权访问");
        }
        AiChatSession session = aiChatSessionService.getChatSessionBySessionId(sessionId, userId);
        if (session == null) {
            throw new BusinessException(404, "会话不存在或无权访问");
        }

        AiChatMessage target = aiChatMessageService.getMessageById(assistantMessageId, sessionId, userId);
        if (target == null) {
            throw new BusinessException(404, "目标消息不存在或无权访问");
        }
        if (target.getRole() != ChatRoleEnum.ASSISTANT) {
            throw new BusinessException(400, "只能重新生成AI回复消息");
        }
        if (target.getIsTemp() != null && target.getIsTemp() != 0) {
            throw new BusinessException(400, "目标消息尚未生成完成，不能重新生成");
        }
        if (target.getParentMsgId() == null) {
            throw new BusinessException(400, "目标消息缺少关联的用户消息");
        }

        AiChatMessage latestVisible = aiChatMessageService.getLatestVisibleMessage(sessionId, userId);
        if (latestVisible == null || !assistantMessageId.equals(latestVisible.getMessageId())) {
            throw new BusinessException(400, "只能重新生成最后一轮回复");
        }

        AiChatMessage userMessage = aiChatMessageService.getUserMessageByParentMsgId(
                target.getParentMsgId(), sessionId, userId);
        if (userMessage == null || !StringUtils.hasText(userMessage.getContent())) {
            throw new BusinessException(400, "找不到对应的用户问题，无法重新生成");
        }

        String taskId = UUID.randomUUID().toString();
        String userSessionKey = String.format("%d:%s", userId, sessionUuid);
        SessionQueueState state = SESSION_STATES.computeIfAbsent(userSessionKey, key -> new SessionQueueState());

        AiChatQueueTask task = new AiChatQueueTask();
        task.setTaskId(taskId);
        task.setMessage(userMessage.getContent());
        task.setRoleId(session.getRoleId() == null ? 1 : session.getRoleId());
        task.setUserSendTimestamp(System.currentTimeMillis());
        task.setUserMessageId(userMessage.getMessageId());
        task.setIsActiveMessage(Boolean.FALSE);
        task.setRegenerate(Boolean.TRUE);
        task.setRegenerateAssistantMessageId(target.getMessageId());
        task.setRegenerateParentMsgId(target.getParentMsgId());

        synchronized (state) {
            if (state.draining || state.currentTaskKey != null || !state.tasks.isEmpty()) {
                throw new BusinessException(409, "当前会话正在生成回复，请稍后再试");
            }
            state.tasks.offer(task);
            state.draining = true;
            log.info("【重新生成】任务入队成功 taskId:{} userId:{} session:{} targetMessageId:{}",
                    taskId, userId, sessionUuid, target.getMessageId());
        }

        drainNext(state, userId, sessionUuid);
        return sessionUuid + ":" + taskId + ":" + userMessage.getMessageId();
    }

    /**
     * 取消当前会话正在执行的任务（如果有）。重复发送时由 Sink 自身保证只生效一次。
     */
    private void cancelCurrentTask(SessionQueueState state) {
        String currentTaskKey;
        Sinks.Empty<Void> cancelSink;
        synchronized (state) {
            currentTaskKey = state.currentTaskKey;
            cancelSink = state.currentCancelSink;
        }

        if (currentTaskKey == null || cancelSink == null) {
            log.info("【取消任务】ℹ️ 无正在执行的任务，无需取消");
            return;
        }

        log.info("【取消任务】🚨 检测到新任务，立即发送取消信号 → {}", currentTaskKey);
        Sinks.EmitResult result = cancelSink.tryEmitEmpty();
        if (result.isSuccess()) {
            log.info("【取消任务】✅ 已成功发送取消信号（不等待结束） → {}", currentTaskKey);
        } else {
            log.warn("【取消任务】⚠️ 发送取消信号失败: {}", result);
        }
    }

    /**
     * 会话消费循环：从内存队列取下一个任务；队列为空时经过测试钩子延迟后做最终空闲确认。
     * 所有队列/空闲状态迁移都在 synchronized(state) 内完成，不会出现“以为对方会消费”的丢失唤醒。
     */
    private void drainNext(SessionQueueState state, Integer userId, String sessionUuid) {
        String userSessionKey = String.format("%d:%s", userId, sessionUuid);
        AiChatQueueTask nextTask;
        String taskKey = null;
        boolean supersededBeforeStart = false;
        Sinks.Empty<Void> cancelSink = Sinks.empty();

        synchronized (state) {
            nextTask = state.tasks.poll();
            if (nextTask != null) {
                taskKey = sessionUuid + ":" + nextTask.getTaskId();
                state.currentTaskKey = taskKey;
                state.currentCancelSink = cancelSink;
                // 只有普通用户消息参与“最新消息抢占”；主动消息、重新生成任务不截断
                boolean isNormalUserTask = !Boolean.TRUE.equals(nextTask.getIsActiveMessage())
                        && !Boolean.TRUE.equals(nextTask.getRegenerate());
                supersededBeforeStart = isNormalUserTask
                        && state.latestUserTaskId != null
                        && !Objects.equals(state.latestUserTaskId, nextTask.getTaskId());
            }
        }

        if (nextTask == null) {
            handleQueueEmpty(state, userId, sessionUuid, 0);
            return;
        }

        if (supersededBeforeStart) {
            log.info("【队列调度】任务排队期间已被更新的用户消息顶掉，启动后最多放行 {} 个内容句即截断，taskId:{}，userId:{}，sessionUuid:{}",
                    SUPERSEDED_TASK_MAX_SENTENCES, nextTask.getTaskId(), userId, sessionUuid);
        }

        log.info("【队列调度】拿到队列首任务，taskId:{}，userId:{}，sessionUuid:{}",
                nextTask.getTaskId(), userId, sessionUuid);

        AiChatDTO dto = new AiChatDTO();
        dto.setSessionUuid(sessionUuid);
        dto.setTaskId(nextTask.getTaskId());
        dto.setMessage(nextTask.getMessage());
        dto.setRoleId(nextTask.getRoleId());
        dto.setUserId(userId);
        dto.setUserSendTimestamp(nextTask.getUserSendTimestamp());
        dto.setUserMessageId(nextTask.getUserMessageId());
        dto.setIsActiveMessage(nextTask.getIsActiveMessage());
        dto.setRegenerate(nextTask.getRegenerate());
        dto.setRegenerateAssistantMessageId(nextTask.getRegenerateAssistantMessageId());
        dto.setRegenerateParentMsgId(nextTask.getRegenerateParentMsgId());

        String currentKey = taskKey;
        boolean truncateAfterSuperseded = supersededBeforeStart;
        Mono.defer(() -> runStreamTask(dto, cancelSink, truncateAfterSuperseded))
                .onErrorResume(e -> {
                    log.error("【队列调度】任务执行失败，taskId:{}", nextTask.getTaskId(), e);
                    return Mono.empty();
                })
                .doFinally(signal -> {
                    synchronized (state) {
                        if (Objects.equals(state.currentTaskKey, currentKey)) {
                            state.currentTaskKey = null;
                            state.currentCancelSink = null;
                        }
                    }
                    log.info("【队列调度】任务处理完成，taskId:{}，信号类型:{} → {}", nextTask.getTaskId(), signal, userSessionKey);
                    drainNext(state, userId, sessionUuid);
                })
                .subscribe(
                        unused -> {
                        },
                        e -> log.error("【队列调度】消费者任务订阅异常 → {}", userSessionKey, e)
                );
    }

    /**
     * 队列为空时的退出/唤醒确认：
     * phase=0 对应“最后一个任务结束后的退出窗口”（exitDelay 钩子）；
     * phase=1 对应“最终清空 draining 标记前的窗口”（unlockDelay 钩子）。
     * 延迟期间消费者仍保持 draining=true；新消息直接入队，延迟结束后复查队列即可接住。
     */
    private void handleQueueEmpty(SessionQueueState state, Integer userId, String sessionUuid, int phase) {
        String userSessionKey = String.format("%d:%s", userId, sessionUuid);
        long delayMs = phase == 0 ? QueueTestHooks.getExitDelayMs() : QueueTestHooks.getUnlockDelayMs();
        if (delayMs > 0) {
            Mono.delay(Duration.ofMillis(delayMs))
                    .doOnSubscribe(s -> {
                        if (phase == 0) {
                            QueueTestHooks.enterExitDelay();
                        } else {
                            QueueTestHooks.enterUnlockDelay();
                        }
                    })
                    .doFinally(signal -> {
                        if (phase == 0) {
                            QueueTestHooks.leaveExitDelay();
                        } else {
                            QueueTestHooks.leaveUnlockDelay();
                        }
                    })
                    .subscribe(
                            ignored -> {
                            },
                            e -> {
                                log.error("【队列调度】退出等待异常 → {}", userSessionKey, e);
                                finalizeIdle(state, userId, sessionUuid);
                            },
                            () -> {
                                if (phase == 0) {
                                    // 延迟结束，重新走一遍取任务流程
                                    drainNext(state, userId, sessionUuid);
                                } else {
                                    finalizeIdle(state, userId, sessionUuid);
                                }
                            }
                    );
            return;
        }

        if (phase == 0) {
            handleQueueEmpty(state, userId, sessionUuid, 1);
            return;
        }

        finalizeIdle(state, userId, sessionUuid);
    }

    private void finalizeIdle(SessionQueueState state, Integer userId, String sessionUuid) {
        String userSessionKey = String.format("%d:%s", userId, sessionUuid);
        synchronized (state) {
            if (state.tasks.isEmpty()) {
                state.draining = false;
                log.info("【队列调度】队列为空且无新任务，消费者退出 → {}", userSessionKey);
                return;
            }
        }
        // 退出前复查发现新任务（或延迟期间有新任务入队），继续消费
        log.info("【队列调度】退出前复查发现新任务，继续消费 → {}", userSessionKey);
        drainNext(state, userId, sessionUuid);
    }

    @Override
    public void createAndSubmitAiChatTask(String message) {
        AiChatDTO aiChatDTO = new AiChatDTO();
        aiChatDTO.setSessionUuid("f8b12087-af0b-4370-bad5-84f41b6bd6a7");
        aiChatDTO.setTaskId(UUID.randomUUID().toString());
        aiChatDTO.setMessage(message);
        aiChatDTO.setRoleId(1);
        aiChatDTO.setUserSendTimestamp(System.currentTimeMillis());
        aiChatDTO.setUserMessageId(SnowflakeGenerator.generateId());
        aiChatDTO.setIsActiveMessage(Boolean.FALSE);
        aiChatDTO.setUserId(2);
        addAiChatTaskToQueue(aiChatDTO);
    }

    /**
     * 真正执行AI流式对话
     */
    @Override
    public Mono<Void> startAiStreamChatTask(AiChatDTO aiChatDTO) {
        String uniqueKey = aiChatDTO.getSessionUuid() + ":" + aiChatDTO.getTaskId();
        Sinks.Empty<Void> cancelSink = Sinks.empty();
        return runStreamTask(aiChatDTO, cancelSink, false);
    }

    private Mono<Void> runStreamTask(AiChatDTO aiChatDTO, Sinks.Empty<Void> cancelSink) {
        return runStreamTask(aiChatDTO, cancelSink, false);
    }

    private Mono<Void> runStreamTask(AiChatDTO aiChatDTO, Sinks.Empty<Void> cancelSink, boolean supersededBeforeStart) {
        String uniqueKey = aiChatDTO.getSessionUuid() + ":" + aiChatDTO.getTaskId();

        // 1. 取消收尾状态 + 实际交付账本（唯一状态源，外层流控与落库 Advisor 共用）
        StreamFlowController flowController = new StreamFlowController();
        aiChatDTO.setFlowController(flowController);

        // 排队期间已被后续用户消息顶掉：启动时就预置截断预算，输出满 N 个内容句后立即停止
        if (supersededBeforeStart) {
            flowController.presetCancellationBudget(SUPERSEDED_TASK_MAX_SENTENCES);
            log.info("【流式任务】[{}] 任务启动前已被更新的用户消息顶掉，预置最多 {} 个内容句的截断预算",
                    uniqueKey, SUPERSEDED_TASK_MAX_SENTENCES);
        }

        // 3. 取消信号监听（仅监听，不阻塞主流程）
        Mono<Void> cancelHandler = cancelSink.asMono()
                .doOnSuccess(v -> {
                    log.info("【流式任务】[{}] 收到取消信号，允许当前回复再输出最多 {} 个内容分片收尾，随后立即取消上游模型流",
                            uniqueKey, StreamFlowController.POST_CANCEL_CHUNKS);
                    flowController.requestCancel();
                });

        // 4. 主任务逻辑：取消后的收尾分片达到上限时，Flux 层通过 takeUntil 立即取消上游订阅
        Mono<Void> mainTask = fluxChatService.newStreamChatWithStorageAndPushAndTelegram(aiChatDTO, flowController)
                .then(Mono.defer(() -> {
                    if (flowController.isCancelled() && !flowController.isEndDelivered()) {
                        log.info("【流式任务】[{}] 收尾分片已下发且上游已取消，现在发送取消结束帧", uniqueKey);
                        fluxChatService.sendCancellationFrame(uniqueKey, aiChatDTO.getUserId());
                    } else if (flowController.isCancelled()) {
                        log.info("【流式任务】[{}] 正常结束帧已推送，跳过取消结束帧", uniqueKey);
                    }
                    return Mono.empty();
                }))
                // 主任务开始时，同时订阅取消监听（不阻塞）
                .doOnSubscribe(subscription -> cancelHandler.subscribe()).then();

        // 5. 只等待主任务完成！取消监听是后台运行，不阻塞流程
        return mainTask
                .doFinally(signal -> {
                    log.info("【流式任务】[{}] 全部流程完成，最终清理，信号类型: {}", uniqueKey, signal);
                });
    }
}