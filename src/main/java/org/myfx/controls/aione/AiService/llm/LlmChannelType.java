package org.myfx.controls.aione.AiService.llm;

/**
 * 模型调用通道类型。
 */
public enum LlmChannelType {

    /** 爬虫型：调 DeepSeek Web 包装后端（OpenAI 兼容 /chat/completions） */
    CRAWLER,
    /** Key 型：OpenAI 兼容 API（连接配置复用 spring.ai.openai.*） */
    API_KEY,
    /** 本地型：Ollama（连接配置复用 spring.ai.ollama.*） */
    LOCAL,
    /** 本地假模型，不走网络，用于验证路由 */
    MOCK;

    public static LlmChannelType parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("llm.models.*.type 不能为空");
        }
        try {
            // 配置里允许写 api-key / API_KEY / api_key
            return LlmChannelType.valueOf(raw.trim().toUpperCase().replace('-', '_'));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("未知通道类型 [" + raw + "]，可选：CRAWLER / API_KEY / LOCAL / MOCK");
        }
    }
}