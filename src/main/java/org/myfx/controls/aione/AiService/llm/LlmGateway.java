package org.myfx.controls.aione.AiService.llm;

import org.myfx.controls.aione.AiService.aiClient.AMTest.AiModelClient;

/**
 * 业务层唯一可见的模型入口：按用途拿模型，不关心通道与连接细节。
 */
public interface LlmGateway {

    /**
     * 按用途解析模型（失败的用途会在启动时就被拦截，这里兜底抛 {@link LlmChannelException}）。
     */
    AiModelClient resolve(Purpose purpose);

    default AiModelClient main() {
        return resolve(Purpose.MAIN_CHAT);
    }

    default AiModelClient summary() {
        return resolve(Purpose.SUMMARY);
    }
}