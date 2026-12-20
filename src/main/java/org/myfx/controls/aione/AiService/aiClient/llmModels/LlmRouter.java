package org.myfx.controls.aione.AiService.aiClient.llmModels;

import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.aiClient.AMTest.AiModelClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

/**
 * 模型插槽路由器
 * <p>
 * 三级选择逻辑：
 * 1. 短期模型（short-term）：优先级最高，配了就用
 * 2. 长期模型（long-term）：默认模型，短期没配就用这个
 * 3. 两个都没配 → 抛友好异常，全局异常处理器返回 503
 * <p>
 * 测试模型（test）：独立方法，跟主链路隔离
 */
@Slf4j
@Component
public class LlmRouter {

    private final ApplicationContext applicationContext;

    @Value("${llm.long-term.active:}")
    private String longTermName;

    @Value("${llm.short-term.active:}")
    private String shortTermName;

    @Value("${llm.test.active:}")
    private String testName;

    public LlmRouter(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    /**
     * 获取主对话模型（短期优先，fallback 长期）
     */
    public AiModelClient getMain() {
        // 1. 短期优先
        if (notBlank(shortTermName)) {
            try {
                AiModelClient client = applicationContext.getBean(shortTermName, AiModelClient.class);
                log.info("【主模型】使用短期模型: {}", shortTermName);
                return client;
            } catch (Exception e) {
                log.warn("【主模型】短期模型[{}]不存在，降级到长期模型", shortTermName);
            }
        }
        // 2. fallback 长期
        if (notBlank(longTermName)) {
            try {
                AiModelClient client = applicationContext.getBean(longTermName, AiModelClient.class);
                log.info("【主模型】使用长期模型: {}", longTermName);
                return client;
            } catch (Exception e) {
                log.error("【主模型】长期模型[{}]不存在", longTermName, e);
            }
        }
        // 3. 都没有
        throw new LlmNotConfiguredException("未配置任何可用模型，请在 application.properties 检查 llm.long-term.active / llm.short-term.active");
    }

    /**
     * 获取测试模型（独立，不参与主链路）
     */
    public AiModelClient getTest() {
        if (notBlank(testName)) {
            return applicationContext.getBean(testName, AiModelClient.class);
        }
        throw new LlmNotConfiguredException("未配置测试模型，请检查 llm.test.active");
    }

    private boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    /**
     * 模型未配置异常（全局异常处理器会捕获并返回友好提示）
     */
    public static class LlmNotConfiguredException extends RuntimeException {
        public LlmNotConfiguredException(String msg) {
            super(msg);
        }
    }
}
