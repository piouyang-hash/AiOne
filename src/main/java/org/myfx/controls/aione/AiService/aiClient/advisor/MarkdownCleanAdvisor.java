package org.myfx.controls.aione.AiService.aiClient.advisor;

import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.utils.AiMarkdownStreamCleaner;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

@Slf4j
public class MarkdownCleanAdvisor implements BaseAdvisor {

    // 执行顺序49，在文本分割Advisor(60)之后执行
    @Override
    public int getOrder() {
        return 49;
    }

    @Override
    public String getName() {
        return "MarkdownCleanAdvisor";
    }

    /**
     * 流式处理入口：文本分割完成后，逐分片清洗Markdown语法
     */
    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        // 1. 执行上游链路（包含你的MySmartSplitterAdvisor文本分句逻辑）
        Flux<ChatClientResponse> splitResponseFlux = chain.nextStream(request);

        // 2. 同一个流复用同一份清洗状态，支持 Markdown 标记被分句切到两个分片
        return Flux.defer(() -> {
            AiMarkdownStreamCleaner.StreamCleaner cleaner = new AiMarkdownStreamCleaner.StreamCleaner();
            AtomicReference<ChatClientResponse> lastResponse = new AtomicReference<>();

            Flux<ChatClientResponse> cleaned = splitResponseFlux.concatMap(response -> {
                if (response == null || response.chatResponse() == null
                        || response.chatResponse().getResult() == null
                        || response.chatResponse().getResult().getOutput() == null) {
                    return Mono.justOrEmpty(response);
                }

                lastResponse.set(response);
                String rawText = response.chatResponse()
                        .getResult()
                        .getOutput()
                        .getText();

                if (rawText == null || rawText.isBlank()) {
                    return Mono.just(response);
                }

                String cleanText = cleaner.feed(rawText);
                if (cleanText.isEmpty()) {
                    // 当前分片全部是 Markdown 标记（例如围栏行），不向下游发送空分片
                    return Mono.empty();
                }

                if (rawText.equals(cleanText)) {
                    return Mono.just(response);
                }

                ChatClientResponse cleanResponse = copyResponseWithNewContent(response, cleanText);
                return Mono.just(cleanResponse);
            });

            Flux<ChatClientResponse> tail = Flux.defer(() -> {
                String remaining = cleaner.finish();
                ChatClientResponse last = lastResponse.get();
                if (remaining == null || remaining.isEmpty() || last == null) {
                    return Flux.empty();
                }
                return Flux.just(copyResponseWithNewContent(last, remaining));
            });

            return cleaned.concatWith(tail);
        });
    }

    /**
     * 复制响应对象，替换AI输出文本（复用你分割器里的构造逻辑）
     */
    private ChatClientResponse copyResponseWithNewContent(ChatClientResponse original, String newContent) {
        Generation generation = new Generation(new AssistantMessage(newContent));
        ChatResponse chatResponse = new ChatResponse(java.util.List.of(generation));

        if (original != null) {
            return original.mutate().chatResponse(chatResponse).build();
        }
        return ChatClientResponse.builder()
                .chatResponse(chatResponse)
                .build();
    }

    // 以下非流式接口全部返回null，无需实现
    @Override
    public ChatClientRequest before(ChatClientRequest chatClientRequest, AdvisorChain advisorChain) {
        return null;
    }

    @Override
    public ChatClientResponse after(ChatClientResponse chatClientResponse, AdvisorChain advisorChain) {
        return null;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest chatClientRequest, CallAdvisorChain callAdvisorChain) {
        return null;
    }
}