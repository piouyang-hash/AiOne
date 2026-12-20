package org.myfx.controls.aione.AiService.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 星辰 MaaS Spark-X2.6 测试接口
 * <p>
 * 路由前缀：/ai/spark-x26
 *   GET /ai/spark-x26/chat?msg=你好       同步
 *   GET /ai/spark-x26/stream?msg=你好     流式 SSE
 */
@RestController
@RequestMapping("/ai/spark-x26")
@Tag(name = "Spark-X2.6 测试", description = "星辰 MaaS 新模型测试接口")
public class SparkX26TestController {

    private final RestClient restClient;
    private final String model;

    public SparkX26TestController(@Qualifier("sparkX26RestClient") RestClient restClient,
                                  @Qualifier("sparkX26ModelName") String model) {
        this.restClient = restClient;
        this.model = model;
    }

    @Operation(summary = "同步测试", description = "GET /ai/spark-x26/chat?msg=你好")
    @GetMapping("/chat")
    @SuppressWarnings("unchecked")
    public Map<String, Object> chat(@RequestParam String msg) {
        Map<String, Object> body = Map.of(
                "model", model,
                "messages", List.of(Map.of("role", "user", "content", msg))
        );
        Map<String, Object> resp = restClient.post()
                .uri("/v2/chat/completions")
                .body(body)
                .retrieve()
                .body(Map.class);
        return resp;
    }

    @Operation(summary = "流式测试（SSE）", description = "GET /ai/spark-x26/stream?msg=你好")
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> stream(@RequestParam String msg) {
        Map<String, Object> body = Map.of(
                "model", model,
                "messages", List.of(Map.of("role", "user", "content", msg)),
                "stream", true
        );
        // 简单模拟流式：先同步拿到完整回复，再按字符吐出来
        // 真要 SSE 流得用 WebClient + text/event-stream 解析，后面再做
        Map<String, Object> resp = restClient.post()
                .uri("/v2/chat/completions")
                .body(body)
                .retrieve()
                .body(Map.class);

        String content = extractContent(resp);
        return Flux.fromArray(content.split(""))
                .delayElements(Duration.ofMillis(30));
    }

    @SuppressWarnings("unchecked")
    private String extractContent(Map<String, Object> resp) {
        try {
            List<Map<String, Object>> choices = (List<Map<String, Object>>) resp.get("choices");
            Map<String, Object> message = (Map<String, Object>) choices.get(0).get("message");
            return (String) message.get("content");
        } catch (Exception e) {
            return "解析失败: " + resp;
        }
    }
}
