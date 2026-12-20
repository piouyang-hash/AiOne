package org.myfx.controls.aione.AiService.llm;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * LLM 配置：
 * <pre>
 * llm.models.&lt;档案id&gt;.*        → 模型档案（通道类型、模型名、地址、超时...）
 * llm.purposes.&lt;用途alias&gt;=档案id → 用途路由
 * </pre>
 */
@Data
@Component
@ConfigurationProperties(prefix = "llm")
public class LlmProperties {

    /** key = 模型档案 id */
    private Map<String, LlmModelSpec> models = new LinkedHashMap<>();

    /** key = Purpose.alias()，value = 模型档案 id */
    private Map<String, String> purposes = new LinkedHashMap<>();
}