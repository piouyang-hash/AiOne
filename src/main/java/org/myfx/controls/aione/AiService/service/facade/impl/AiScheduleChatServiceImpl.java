package org.myfx.controls.aione.AiService.service.facade.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.dto.AiChatDTO;
import org.myfx.controls.aione.AiService.dto.AiInternalChatDTO;
import org.myfx.controls.aione.AiService.entity.ai_chat_db.AiChatSession;
import org.myfx.controls.aione.AiService.service.base.ai_chat_db.AiChatSessionService;
import org.myfx.controls.aione.AiService.service.facade.AiScheduleChatService;
import org.myfx.controls.aione.AiService.service.facade.ChatTaskService;
import org.myfx.controls.aione.ServiceCommon.utils.SnowflakeGenerator;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.UUID;

/**
 * AI 主动消息统一内部入口实现。
 * 只负责把主动消息整理成现有聊天任务并提交队列；
 * 真正的模型调用、流式切句、落库、WebSocket 推送全部复用聊天主链路。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiScheduleChatServiceImpl implements AiScheduleChatService {

    private static final String ACTIVE_EVENT_DEDUP_KEY_PREFIX = "ai:active:event:";
    private static final Duration ACTIVE_EVENT_DEDUP_TTL = Duration.ofMinutes(10);

    private final ChatTaskService chatTaskService;
    private final AiChatSessionService aiChatSessionService;
    private final StringRedisTemplate stringRedisTemplate;

    @Override
    public String triggerAiActiveMessage(AiInternalChatDTO aiInternalChatDTO) {
        validateParams(aiInternalChatDTO);

        String taskId = UUID.randomUUID().toString();
        String eventId = normalize(aiInternalChatDTO.getEventId());
        String dedupKey = null;
        boolean dedupAcquired = false;

        if (eventId != null) {
            dedupKey = ACTIVE_EVENT_DEDUP_KEY_PREFIX + eventId;
            Boolean first = stringRedisTemplate.opsForValue()
                    .setIfAbsent(dedupKey, taskId, ACTIVE_EVENT_DEDUP_TTL);
            if (Boolean.FALSE.equals(first)) {
                String existingTaskId = stringRedisTemplate.opsForValue().get(dedupKey);
                if (existingTaskId != null) {
                    log.info("【AI主动消息】重复事件，跳过提交 eventId={} existingTaskId={}",
                            eventId, existingTaskId);
                    return existingTaskId;
                }
                log.warn("【AI主动消息】幂等键刚过期，继续提交 eventId={}", eventId);
            } else if (Boolean.TRUE.equals(first)) {
                dedupAcquired = true;
            } else {
                throw new IllegalStateException("AI主动消息幂等键写入失败，eventId=" + eventId);
            }
        }

        try {
            AiChatSession session = resolveTargetSession(aiInternalChatDTO);
            Integer roleId = aiInternalChatDTO.getRoleId() != null
                    ? aiInternalChatDTO.getRoleId()
                    : session.getRoleId();
            if (roleId == null) {
                roleId = 1;
            }

            AiChatDTO chatDTO = new AiChatDTO();
            chatDTO.setUserId(aiInternalChatDTO.getUserId());
            chatDTO.setSessionUuid(session.getSessionUuid());
            chatDTO.setTaskId(taskId);
            chatDTO.setMessage(aiInternalChatDTO.getMessage());
            chatDTO.setRoleId(roleId);
            chatDTO.setUserSendTimestamp(System.currentTimeMillis());
            chatDTO.setUserMessageId(SnowflakeGenerator.generateId());
            chatDTO.setIsActiveMessage(Boolean.TRUE);

            String source = normalize(aiInternalChatDTO.getSource());
            chatTaskService.addAiChatTaskToQueue(chatDTO);

            log.info("【AI主动消息】已提交聊天队列 taskId={} userId={} sessionUuid={} roleId={} eventId={} source={}",
                    taskId, chatDTO.getUserId(), chatDTO.getSessionUuid(), roleId,
                    eventId == null ? "-" : eventId, source == null ? "INTERNAL" : source);
            return taskId;
        } catch (RuntimeException e) {
            if (dedupAcquired && dedupKey != null) {
                stringRedisTemplate.delete(dedupKey);
            }
            throw e;
        }
    }

    private AiChatSession resolveTargetSession(AiInternalChatDTO dto) {
        if (StringUtils.hasText(dto.getSessionUuid())) {
            String sessionUuid = dto.getSessionUuid().trim();
            Long sessionId = aiChatSessionService.getSessionIdByUUID(sessionUuid, dto.getUserId());
            if (sessionId == null) {
                throw new IllegalArgumentException("AI主动消息目标会话不存在，sessionUuid=" + sessionUuid);
            }
            if (!aiChatSessionService.checkSessionIsActive(dto.getUserId(), sessionId)) {
                throw new IllegalArgumentException("AI主动消息目标会话未激活，sessionUuid=" + sessionUuid);
            }
            AiChatSession session = aiChatSessionService.getChatSessionBySessionId(sessionId);
            if (session == null) {
                throw new IllegalArgumentException("AI主动消息目标会话查询失败，sessionUuid=" + sessionUuid);
            }
            return session;
        }

        AiChatSession activeSession = aiChatSessionService.getUserCurrentActiveSession(dto.getUserId());
        if (activeSession == null) {
            throw new IllegalStateException("用户没有激活会话，无法提交AI主动消息，userId=" + dto.getUserId());
        }
        return activeSession;
    }

    private void validateParams(AiInternalChatDTO dto) {
        if (dto == null) {
            throw new IllegalArgumentException("AI主动消息入参不能为空");
        }
        if (dto.getUserId() == null || dto.getUserId() <= 0) {
            throw new IllegalArgumentException("AI主动消息：用户ID（userId）必须为正整数");
        }
        if (!StringUtils.hasText(dto.getMessage())) {
            throw new IllegalArgumentException("AI主动消息：任务书（message）不能为空");
        }
    }

    private String normalize(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}