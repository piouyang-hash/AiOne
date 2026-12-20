package org.myfx.controls.aione.AiService.llm.channel;

import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.llm.LlmChannelException;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 爬虫型通道：把 Spring AI 的 {@link ChatModel} 适配到已有的 DeepSeek Web 包装后端
 * （我的单词本-手机运行版/server/deepseek_backend.py，OpenAI 兼容 POST /chat/completions）。
 * <p>
 * 事实说明：
 * - 爬虫端不是真正的增量流（整段生成完再切片），所以这里 stream() 就是「同步拿整段、一次性 emit」；
 *   后续分句由 MySmartSplitterAdvisor 负责，前端依然是一句句冒出来。
 * - 爬虫端单浏览器串行，请求会排队；超时时间要覆盖它（Python 手动模式默认 900s）。
 * - system 消息的处理（网页端没有 system 角色）由爬虫端自己拼进首轮，这里原样透传 messages 即可。
 */
@Slf4j
public class CrawlerChatModel implements ChatModel {

    /** 单次请求的爬虫后端返回的最大内容长度（日志截断用） */
    private static final int LOG_BODY_LIMIT = 300;

    private final String modelName;
    private final String endpoint;
    private final Duration timeout;
    private final RestClient restClient;

    public CrawlerChatModel(String modelName, String endpoint, Duration timeout) {
        if (endpoint == null || endpoint.isBlank()) {
            throw new IllegalArgumentException("CRAWLER 类型模型必须配置 endpoint（如 http://127.0.0.1:8010）");
        }
        this.modelName = modelName;
        this.endpoint = endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint;
        this.timeout = timeout == null ? Duration.ofSeconds(960) : timeout;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout((int) Math.min(this.timeout.toMillis(), Integer.MAX_VALUE));

        this.restClient = RestClient.builder()
                .baseUrl(this.endpoint)
                .requestFactory(factory)
                .build();
    }

    @Override
    @SuppressWarnings("unchecked")
    public ChatResponse call(Prompt prompt) {
        List<Map<String, String>> messages = flatten(prompt);
        String rid = UUID.randomUUID().toString();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", modelName);
        body.put("messages", messages);
        body.put("stream", false);
        body.put("rid", rid);
        body.put("timeout", timeout.toSeconds());

        long start = System.currentTimeMillis();
        log.info("[crawler] 发送请求 rid={} 消息数={} 等待上限={}s", rid, messages.size(), timeout.toSeconds());

        Map<String, Object> resp;
        try {
            resp = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(Map.class);
        } catch (RestClientResponseException e) {
            String errBody = abbreviate(e.getResponseBodyAsString());
            log.error("[crawler] 请求失败 rid={} HTTP {} body={}", rid, e.getStatusCode().value(), errBody, e);
            throw new LlmChannelException("爬虫模型返回错误(HTTP " + e.getStatusCode().value() + "): " + errBody, e);
        } catch (Exception e) {
            log.error("[crawler] 请求失败 rid={} endpoint={} 原因={}", rid, endpoint, e.getMessage(), e);
            throw new LlmChannelException("爬虫模型调用失败(" + endpoint + "): " + e.getMessage(), e);
        }

        String content = extractContent(resp);
        log.info("[crawler] 收到回复 rid={} 耗时={}ms 字数={}", rid, System.currentTimeMillis() - start, content.length());
        return new ChatResponse(List.of(new Generation(new AssistantMessage(content))));
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        // 爬虫后端没有真正的增量流：整段拿到后一次性 emit。
        // 订阅时切到 boundedElastic，避免阻塞调用方线程。
        return Mono.fromCallable(() -> call(prompt))
                .subscribeOn(Schedulers.boundedElastic())
                .flux();
    }

    /**
     * Spring AI Prompt → 爬虫端 messages（role/content 平铺）。
     */
    private List<Map<String, String>> flatten(Prompt prompt) {
        List<Map<String, String>> messages = new ArrayList<>();
        if (prompt == null || prompt.getInstructions() == null) {
            return messages;
        }
        for (Message m : prompt.getInstructions()) {
            String role = switch (m.getMessageType()) {
                case SYSTEM -> "system";
                case ASSISTANT -> "assistant";
                default -> "user"; // USER / TOOL 统一当普通输入
            };
            Map<String, String> item = new LinkedHashMap<>();
            item.put("role", role);
            item.put("content", m.getText() == null ? "" : m.getText());
            messages.add(item);
        }
        return messages;
    }

    /**
     * 从 OpenAI 兼容响应里取 choices[0].message.content。
     */
    private String extractContent(Map<String, Object> resp) {
        if (resp == null) {
            throw new LlmChannelException("爬虫模型返回空响应");
        }
        Object choicesObj = resp.get("choices");
        if (choicesObj instanceof List<?> choices && !choices.isEmpty()) {
            Object first = choices.get(0);
            if (first instanceof Map<?, ?> firstMap) {
                Object msg = firstMap.get("message");
                if (msg instanceof Map<?, ?> msgMap && msgMap.get("content") != null) {
                    return msgMap.get("content").toString();
                }
            }
        }
        throw new LlmChannelException("爬虫模型响应缺少 choices[0].message.content: " + abbreviate(String.valueOf(resp)));
    }

    private String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= LOG_BODY_LIMIT ? s : s.substring(0, LOG_BODY_LIMIT) + "...";
    }
}