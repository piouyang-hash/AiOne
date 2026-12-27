package org.myfx.controls.aione.AiService.service.facade;

import org.myfx.controls.aione.AiService.dto.AiChatDTO;
import org.myfx.controls.aione.AiService.dto.RegenerateChatDTO;
import reactor.core.publisher.Mono;

/**
 * AI聊天任务服务接口
 */
public interface ChatTaskService {

    /**
     * 添加AI聊天任务到会话内存队列
     * @param aiChatDTO 聊天请求参数
     */
    void addAiChatTaskToQueue(AiChatDTO aiChatDTO);

    /**
     * 提交“重新生成最后一轮 AI 回复”任务
     *
     * @param dto    前端请求：会话UUID + 目标 AI 消息ID
     * @param userId 当前登录用户ID
     * @return "{sessionUuid}:{taskId}:{userMessageId}"
     */
    String addRegenerateTaskToQueue(RegenerateChatDTO dto, Integer userId);

    /**
     * 仅通过消息内容，自动组装AiChatDTO并提交任务到队列
     * @param message 用户消息内容
     */
    void createAndSubmitAiChatTask(String message);

    /**
     * 开启AI流式输出对话任务，并将流式结果分片存储到Redis
     * @param aiChatDTO AI聊天请求参数
     */
    Mono<Void> startAiStreamChatTask(AiChatDTO aiChatDTO);

}
