package org.myfx.controls.aione.AiService.llm;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.aiClient.AMTest.AiModelClient;
import org.myfx.controls.aione.AiService.aiClient.AiClientHelper;
import org.myfx.controls.aione.AiService.llm.channel.CrawlerChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 唯一的模型路由实现：
 * <ul>
 *   <li>启动时按 {@code llm.models.*} 构建各通道的 ChatClient（爬虫 / Key / 本地 / Mock）</li>
 *   <li>按 {@code llm.purposes.<用途>} 建立「用途 → 模型档案」路由</li>
 *   <li>配置错误启动即失败；启动打一张路由表；每次调用不再打日志</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DefaultLlmGateway implements LlmGateway {

    private final LlmProperties properties;
    private final AiClientHelper aiClientHelper;
    private final ObjectProvider<OllamaChatModel> ollamaChatModelProvider;
    private final ObjectProvider<OpenAiChatModel> openAiChatModelProvider;

    private final Map<String, AiModelClient> clients = new LinkedHashMap<>();
    private final Map<Purpose, AiModelClient> routes = new EnumMap<>(Purpose.class);

    @PostConstruct
    public void init() {
        properties.getModels().forEach((id, spec) -> {
            try {
                clients.put(id, build(id, spec));
            } catch (Exception e) {
                throw new IllegalStateException("初始化模型档案失败 [" + id + "]: " + e.getMessage(), e);
            }
        });

        for (Purpose purpose : Purpose.values()) {
            String modelId = properties.getPurposes().get(purpose.alias());
            if (modelId == null || modelId.isBlank()) {
                continue;
            }
            AiModelClient client = clients.get(modelId);
            if (client == null) {
                throw new IllegalStateException("用途 [" + purpose.alias() + "] 指向了不存在的模型档案: " + modelId);
            }
            routes.put(purpose, client);
        }

        log.info("================ LLM 路由表 ================");
        properties.getModels().forEach((id, spec) ->
                log.info("模型档案 [{}] 通道={} 模型={}", id, LlmChannelType.parse(spec.getType()), spec.getModel()));
        for (Purpose purpose : Purpose.values()) {
            AiModelClient client = routes.get(purpose);
            log.info("用途 [{}] -> {}", purpose.alias(), client == null ? "（未配置，调用会报错）" : client.getModelName());
        }
        log.info("=========================================");
    }

    @Override
    public AiModelClient resolve(Purpose purpose) {
        AiModelClient client = routes.get(purpose);
        if (client == null) {
            throw new LlmChannelException("未配置用途 [" + purpose.alias()
                    + "] 对应的模型，请在 application.properties 中配置 llm.purposes." + purpose.alias());
        }
        return client;
    }

    private AiModelClient build(String id, LlmModelSpec spec) {
        LlmChannelType type = LlmChannelType.parse(spec.getType());
        String modelName = (spec.getModel() == null || spec.getModel().isBlank()) ? id : spec.getModel();

        ChatClient chatClient = switch (type) {
            case CRAWLER -> ChatClient.builder(new CrawlerChatModel(modelName, spec.getEndpoint(), spec.getTimeout()))
                    .defaultOptions(ChatOptions.builder().model(modelName))
                    .build();
            case LOCAL -> aiClientHelper.buildChatClient(requireOllama(), modelName);
            case API_KEY -> aiClientHelper.buildChatClient(requireOpenAi(), modelName);
            case MOCK -> aiClientHelper.buildChatClient(new MockChatModel(), modelName);
        };
        return new AiModelClient(chatClient, id, spec.getInputTypeId(), spec.getOutputTypeId());
    }

    private OllamaChatModel requireOllama() {
        OllamaChatModel model = ollamaChatModelProvider.getIfAvailable();
        if (model == null) {
            throw new IllegalStateException("LOCAL 通道依赖 OllamaChatModel（请检查 spring.ai.ollama.* 配置）");
        }
        return model;
    }

    private OpenAiChatModel requireOpenAi() {
        OpenAiChatModel model = openAiChatModelProvider.getIfAvailable();
        if (model == null) {
            throw new IllegalStateException("API_KEY 通道依赖 OpenAiChatModel（请检查 spring.ai.openai.* 配置）");
        }
        return model;
    }

    /**
     * 本地假模型（替代旧的 streamTestChatClient 测试 bean）：不走网络。
     * call 返回固定文本；stream 每 100ms 吐一个字，用于测试流式 / 切句 / WebSocket 推送链路。
     */
    private static class MockChatModel implements ChatModel {

        private static final String TEST_TEXT = "Flux是Reactor框架的核心组件，用于表示0到N个元素的异步流式序列，支持非阻塞式处理。它能逐元素发射数据、处理错误并完成流，还内置背压机制避免数据积压。在Spring WebFlux中，Flux常用来实现流式响应，比如SSE推送、批量数据异步返回，是响应式编程中处理多元素场景的首选。";

        @Override
        public ChatResponse call(Prompt prompt) {
            return new ChatResponse(List.of(new Generation(new AssistantMessage(TEST_TEXT))));
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.fromStream(TEST_TEXT.chars().mapToObj(c -> String.valueOf((char) c)))
                    .delayElements(Duration.ofMillis(100))
                    .map(chunk -> new ChatResponse(List.of(new Generation(new AssistantMessage(chunk)))));
        }
    }
}