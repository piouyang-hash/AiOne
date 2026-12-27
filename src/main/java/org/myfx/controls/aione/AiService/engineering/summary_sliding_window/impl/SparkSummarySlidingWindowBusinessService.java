package org.myfx.controls.aione.AiService.engineering.summary_sliding_window.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.aiClient.SpringAiPromptConvertUtil;
import org.myfx.controls.aione.AiService.aiClient.llmModels.SummaryLlmClient;
import org.myfx.controls.aione.AiService.engineering.summary_sliding_window.SummaryConversationHistoryQueryService;
import org.myfx.controls.aione.AiService.engineering.summary_sliding_window.SummarySlidingWindowBusinessService;
import org.myfx.controls.aione.AiService.entity.ai_chat_db.AiChatMessage;
import org.myfx.controls.aione.AiService.entity.ai_chat_db.AiChatSessionSystemPrompt;
import org.myfx.controls.aione.AiService.service.base.ai_chat_db.AiChatSessionSystemPromptService;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 滑动窗口总结业务实现类。
 * 通过 {@link SummaryLlmClient} 走 SUMMARY 用途路由调用总结模型，不再返回占位文案。
 */
@Slf4j
@Service("sparkSummarySlidingWindowBusinessService")
@RequiredArgsConstructor
public class SparkSummarySlidingWindowBusinessService implements SummarySlidingWindowBusinessService {

    private static final String SUMMARY_SYSTEM_PROMPT = """
            你是对话历史摘要助手。请将给出的对话内容压缩为一份简洁、可继续用于后续对话的中文摘要。
            要求：
            1. 只保留事实、用户偏好、关键决定、待办和未解决的问题；
            2. 严格基于给定对话，不编造、不扩展任何未提及的信息；
            3. 不要输出“总结完毕”“以下是摘要”等空话或前缀；
            4. 输出一段紧凑的纯文本摘要，不要 Markdown 标题或代码块。
            """;

    private static final String MERGE_SUMMARY_SYSTEM_PROMPT = """
            你是对话历史摘要助手。请把“已有历史摘要”和“新增对话”合并为一份更新后的中文摘要。
            要求：
            1. 保留已有摘要中仍然有效的事实、用户偏好、关键决定、待办和未解决的问题；
            2. 加入新增对话里的有效信息，去除重复和过时内容；
            3. 严格基于给定材料，不编造、不扩展任何未提及的信息；
            4. 不要输出“总结完毕”“以下是摘要”等空话或前缀；
            5. 输出一段紧凑的纯文本摘要，不要 Markdown 标题或代码块。
            """;

    private final SummaryConversationHistoryQueryService summaryConversationHistoryQueryService;
    private final SummaryLlmClient summaryLlmClient;
    private final AiChatSessionSystemPromptService aiChatSessionSystemPromptService;

    @Override
    public String summarizeConversationWithSlidingWindow(Integer userId, Long sessionId) {
        List<AiChatMessage> targetHistory = summaryConversationHistoryQueryService.querySummaryTargetConversationHistory(userId, sessionId);

        // 无需总结：直接返回null
        if (targetHistory == null || targetHistory.isEmpty()) {
            return null;
        }

        List<Message> targetMessages = SpringAiPromptConvertUtil.convertToMessageList(targetHistory);
        if (targetMessages.isEmpty()) {
            log.warn("【滑动窗口总结】待总结消息转换后为空，跳过本次总结 → userId:{}, sessionId:{}", userId, sessionId);
            return null;
        }

        String previousSummary = loadLatestSummary(userId, sessionId);
        boolean hasPreviousSummary = StringUtils.hasText(previousSummary);
        String systemPrompt = hasPreviousSummary ? MERGE_SUMMARY_SYSTEM_PROMPT : SUMMARY_SYSTEM_PROMPT;
        String userInput = buildSummaryInput(previousSummary, targetMessages);

        try {
            String summaryResult = summaryLlmClient.getClient()
                    .prompt(new Prompt(List.of(new SystemMessage(systemPrompt), new UserMessage(userInput))))
                    .call()
                    .content();

            if (!StringUtils.hasText(summaryResult)) {
                log.warn("【滑动窗口总结】总结模型返回空内容，跳过保存 → userId:{}, sessionId:{}", userId, sessionId);
                return null;
            }
            String trimmedSummary = summaryResult.trim();
            log.info("【滑动窗口总结】总结完成 → userId:{}, sessionId:{}, 待总结消息数:{}, 是否有旧摘要:{}, 摘要长度:{}",
                    userId, sessionId, targetMessages.size(), hasPreviousSummary, trimmedSummary.length());
            return trimmedSummary;
        } catch (Exception e) {
            // 总结失败不影响主回复，但不写入错误文案到摘要表
            log.error("【滑动窗口总结】调用总结模型失败，跳过本次保存 → userId:{}, sessionId:{}", userId, sessionId, e);
            return null;
        }
    }

    private String loadLatestSummary(Integer userId, Long sessionId) {
        AiChatSessionSystemPrompt latestPrompt = aiChatSessionSystemPromptService.getLatestHistorySummarySystemPrompt(userId, sessionId);
        if (latestPrompt == null || !StringUtils.hasText(latestPrompt.getSystemPrompt())) {
            return null;
        }
        return latestPrompt.getSystemPrompt().trim();
    }

    private String buildSummaryInput(String previousSummary, List<Message> targetMessages) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(previousSummary)) {
            sb.append("已有历史摘要：\n").append(previousSummary.trim()).append("\n\n");
            sb.append("新增对话：\n");
        }
        for (Message message : targetMessages) {
            String roleName = switch (message.getMessageType()) {
                case USER -> "用户";
                case ASSISTANT -> "助手";
                default -> null;
            };
            if (roleName == null) {
                continue;
            }
            sb.append(roleName).append("：").append(message.getText() == null ? "" : message.getText()).append("\n");
        }
        return sb.toString().trim();
    }
}