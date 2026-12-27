package org.myfx.controls.aione.AiService.service.facade;

import org.myfx.controls.aione.AiService.dto.AiInternalChatDTO;

/**
 * AI 主动消息唯一内部业务接口。
 * <p>
 * 系统主动触发的消息（调度、定时任务、小世界 proactive 事件等）统一走这里；
 * 调用后提交到现有聊天主队列，复用流式生成、消息落库、WebSocket 推送链路。
 */
public interface AiScheduleChatService {

    /**
     * 提交一条 AI 主动消息任务（异步执行，不等待模型回复）。
     *
     * @param aiInternalChatDTO 主动消息内部入参（用户、目标会话、主动消息任务书等）
     * @return 本次提交的流式任务ID，用于日志排查和消息追踪
     */
    String triggerAiActiveMessage(AiInternalChatDTO aiInternalChatDTO);
}