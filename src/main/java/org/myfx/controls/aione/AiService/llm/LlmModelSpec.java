package org.myfx.controls.aione.AiService.llm;

import lombok.Data;

import java.time.Duration;

/**
 * 一个模型档案的配置（对应 llm.models.&lt;id&gt;.*）。
 */
@Data
public class LlmModelSpec {

    /** 通道类型：CRAWLER / API_KEY / LOCAL / MOCK */
    private String type;

    /** 给模型/服务端用的模型名（如 deepseek-web、Lite、gemma4:31b-cloud） */
    private String model;

    /** CRAWLER：爬虫后端地址，如 http://127.0.0.1:8010 */
    private String endpoint;

    /** CRAWLER：等待回复的最长时间（Python 端手动模式默认 900s，这里要大于等于它） */
    private Duration timeout;

    /** MOCK：回复文本文件路径（每次调用实时读取，改文件不用重启） */
    private String replyFile;

    /**
     * API_KEY：透传给 OpenAI 兼容接口的扩展请求体。
     * 例如 DeepSeek 关闭思考模式：{@code extra-body[thinking][type]=disabled}。
     */
    private java.util.Map<String, Object> extraBody;

    /** 计费 token 类型 ID（可空，保留与旧 AiModelClient 兼容的字段） */
    private Long inputTypeId;
    private Long outputTypeId;
}