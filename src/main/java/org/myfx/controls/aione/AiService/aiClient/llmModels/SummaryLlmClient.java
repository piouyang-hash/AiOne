package org.myfx.controls.aione.AiService.aiClient.llmModels;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.aiClient.AMTest.AiModelClient;
import org.myfx.controls.aione.AiService.llm.LlmGateway;
import org.myfx.controls.aione.AiService.llm.Purpose;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

/**
 * 总结小模型门面（保留旧签名，调用方不用改）。
 * <p>
 * 真正的路由 / 通道封装在 {@link LlmGateway} 里：这里只按用途 SUMMARY 取。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SummaryLlmClient {

    private final LlmGateway llmGateway;

    /**
     * 获取当前激活的总结模型 ChatClient。
     */
    public ChatClient getClient() {
        return getAiModelClient().getChatClient();
    }

    /**
     * 获取【完整业务模型客户端】：ChatClient + modelName + inputTypeId + outputTypeId。
     */
    public AiModelClient getAiModelClient() {
        return llmGateway.resolve(Purpose.SUMMARY);
    }
}