package org.myfx.controls.aione.AiService.aiClient.advisor;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.aiClient.advisor.dto.ChatInformationDTO;
import org.myfx.controls.aione.AiService.aiClient.tracking.StreamFlowController;
import org.myfx.controls.aione.AiService.service.upper.ChatMessageStoreService;
import org.myfx.controls.aione.AiService.utils.SplitContentUtils;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 对话存储Advisor（简化版：仅打印用户消息和AI回复）
 * 核心：before存用户问题到context → after取并打印
 * order（越小执行最早）：50
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ConversationStoreAdvisor implements BaseAdvisor {

    private final ChatMessageStoreService chatMessageStoreService;

    /**
     * 前置逻辑：提取用户问题 → 存入DTO → 执行前置存储
     */
    @Override
    public ChatClientRequest before(ChatClientRequest chatClientRequest, AdvisorChain advisorChain) {
        // 1. 获取核心DTO（强非空校验）
        ChatInformationDTO chatInfoDTO = ChatInformationDTO.getFromContext(chatClientRequest.context());
        Assert.notNull(chatInfoDTO, "ChatInformationDTO 不能为空");

        // 2. 执行【前置存储】：普通消息保存用户消息 + 创建AI流式占位符；重新生成复用原消息，不插入新记录
        if (Boolean.TRUE.equals(chatInfoDTO.getRegenerate())) {
            Assert.notNull(chatInfoDTO.getAiMessageId(), "重新生成时目标AI消息ID不能为空");
            Assert.notNull(chatInfoDTO.getUserMessageId(), "重新生成时原用户消息ID不能为空");
            Assert.notNull(chatInfoDTO.getParentMsgId(), "重新生成时父消息ID不能为空");
            log.info("【ConversationStoreAdvisor】重新生成前置：跳过插入用户消息和AI占位消息 | 复用 userMessageId={} aiMessageId={} parentMsgId={}",
                    chatInfoDTO.getUserMessageId(), chatInfoDTO.getAiMessageId(), chatInfoDTO.getParentMsgId());
        } else {
            chatMessageStoreService.saveUserMessageAndCreateAiPlaceholder(chatInfoDTO);
        }

        return chatClientRequest;
    }

    /**
     * 同步模式后置：更新AI最终消息
     */
    @Override
    public ChatClientResponse after(ChatClientResponse chatClientResponse, AdvisorChain advisorChain) {
        // 1. 获取AI完整回复
        String aiReply = "【AI未返回有效回复】";
        if (chatClientResponse.chatResponse() != null && !CollectionUtils.isEmpty(chatClientResponse.chatResponse().getResults())) {
            aiReply = chatClientResponse.chatResponse().getResults().get(0).getOutput().getText();
        }

        // 2. 执行统一存库逻辑
        executeSave(chatClientResponse.context(), aiReply);
        return chatClientResponse;
    }

    /**
     * 流式模式：流终止/取消后执行存库
     */
    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        ChatClientRequest processedRequest = before(request, chain);
        StringBuilder fallbackBuffer = new StringBuilder();

        // 获取DTO
        ChatInformationDTO chatInfoDTO = ChatInformationDTO.getFromContext(processedRequest.context());
        Assert.notNull(chatInfoDTO, "ChatInformationDTO 不能为空");

        AtomicBoolean streamError = new AtomicBoolean(false);
        return chain.nextStream(processedRequest)
                .doOnError(e -> streamError.set(true))
                .doOnNext(response -> {
                    // 收到第一个字符 → 记录开始时间戳
                    if (chatInfoDTO.getAiReplyStartTimestamp() == null) {
                        long startTime = System.currentTimeMillis();
                        chatInfoDTO.setAiReplyStartTimestamp(startTime);
                        log.info("【流式模式】AI开始回复时间戳已记录：{}", startTime);
                    }

                    String text = response.chatResponse().getResults().getFirst().getOutput().getText();
                    if (text != null) {
                        fallbackBuffer.append(text);
                    }
                })
                .doOnTerminate(() -> handleFinalLogic(processedRequest, fallbackBuffer, streamError.get()))
                .doOnCancel(() -> handleFinalLogic(processedRequest, fallbackBuffer, false));
    }

    /**
     * 流式统一收尾（空指针安全版）
     */
    private void handleFinalLogic(ChatClientRequest request, StringBuilder fallbackBuffer, boolean streamError) {
        // 从DTO获取完整原文（优先）
        ChatInformationDTO chatInfoDTO = ChatInformationDTO.getFromContext(request.context());

        // 重新生成失败（模型/系统异常）时保留原AI消息，不把异常前的半截内容覆盖旧回答
        if (streamError && chatInfoDTO != null && Boolean.TRUE.equals(chatInfoDTO.getRegenerate())) {
            log.warn("【ConversationStoreAdvisor】重新生成流异常，保留原AI回复不落库 | aiMessageId={}",
                    chatInfoDTO.getAiMessageId());
            return;
        }

        String dtoAiReply = "";
        if (chatInfoDTO != null) {
            dtoAiReply = Objects.requireNonNullElse(chatInfoDTO.getAiReplyContent(), "");
        }

        // ==================== 【核心修复1】空安全赋值：null 自动转为空字符串 "" ====================
        String finalAiReply = "";
        if (chatInfoDTO != null) {
            finalAiReply = dtoAiReply;
       } else {
            finalAiReply = fallbackBuffer.toString();
        }

        // 取消场景下上游模型流已被 takeUntil 真正取消，数据库只保存实际交付给前端的收尾内容
        StreamFlowController flowController = chatInfoDTO == null ? null : chatInfoDTO.getFlowController();
        if (flowController != null && flowController.isCancelled()) {
            String deliveredContent = flowController.getDeliveredContent();
            log.info("【ConversationStoreAdvisor】检测到取消收尾，按实际交付内容落库 | 生成缓冲长度={} | 实际交付长度={} | 达到收尾上限={}",
                    dtoAiReply.length(), deliveredContent.length(), flowController.isTruncated());
            finalAiReply = deliveredContent;
        }

        // ==================== 【核心修复2】安全判断：只有非空内容才执行保存 ====================
        if (StringUtils.hasText(finalAiReply)) {
            executeSave(request.context(), finalAiReply);
        } else if (chatInfoDTO != null && Boolean.TRUE.equals(chatInfoDTO.getRegenerate())) {
            // 重新生成没有产出任何内容（空回复/取消且无交付）时保留原AI回答，不做占位清理
            log.warn("【ConversationStoreAdvisor】重新生成未产出有效内容，保留原AI回复 | aiMessageId={}",
                    chatInfoDTO.getAiMessageId());
        } else {
            // 无有效 AI 内容（空回复/异常/取消且未产出句子）时清理占位消息，避免留下 is_temp=1 的僵尸记录
            log.warn("【ConversationStoreAdvisor】AI未输出任何有效回复，清理AI占位消息（触发场景：空回复/异常/提前取消）| aiMessageId={}",
                    chatInfoDTO == null ? null : chatInfoDTO.getAiMessageId());
            cleanupPlaceholder(chatInfoDTO);
        }
    }

    /**
     * 清理AI流式占位消息（失败只记录日志，不能反过来打断外层错误帧处理）
     */
    private void cleanupPlaceholder(ChatInformationDTO chatInfoDTO) {
        if (chatInfoDTO == null) {
            return;
        }
        try {
            chatMessageStoreService.deleteAiStreamPlaceholder(chatInfoDTO);
        } catch (Exception e) {
            log.error("【ConversationStoreAdvisor】清理AI占位消息失败 | aiMessageId={}",
                    chatInfoDTO.getAiMessageId(), e);
        }
    }

    /**
     * 核心存库：后置更新AI消息（全DTO模式）
     */
    private void executeSave(Map<String, Object> context, String aiReply) {
        // 1. 获取DTO
        ChatInformationDTO chatInfoDTO = ChatInformationDTO.getFromContext(context);
        Assert.notNull(chatInfoDTO, "ChatInformationDTO 不能为空，存库中止");

        try {
            // 2. 赋值AI回复相关字段
            chatInfoDTO.setAiReplyContent(aiReply);

            // 取消场景下用实际交付的分片重建 splitContentJson，避免切分数据里仍包含未展示的句子
            StreamFlowController flowController = chatInfoDTO.getFlowController();
            if (flowController != null && flowController.isCancelled()) {
                chatInfoDTO.setSplitContentJson(flowController.getDeliveredSplitContentJson());
            }

            // ========== 新增调试打印：排查最后一段为空问题 ==========
            String splitContentJson = chatInfoDTO.getSplitContentJson();
            String lastSegment = SplitContentUtils.getLastSegment(splitContentJson);

            chatInfoDTO.setLastSegment(lastSegment);

            // 3. 执行【后置存储】：更新AI消息 + 更新会话
            chatMessageStoreService.updateAiMessageAndSession(chatInfoDTO);

            log.info("【ConversationStoreAdvisor】后置存储成功 | AI回复长度: {} | 最后一段内容: {}",
                    aiReply.length(), lastSegment);
        } catch (Exception e) {
            log.error("【ConversationStoreAdvisor】后置存储失败", e);
        }
    }

    @Override
    public String getName() { return "ConversationStoreAdvisor"; }

    @Override
    public int getOrder() { return 50; }

}