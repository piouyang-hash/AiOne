package org.myfx.controls.aione.AiService.aiClient.advisor;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MarkdownCleanAdvisorTest {

    @Test
    void cleansFragmentsAndPreservesResponseContext() {
        ChatClientRequest request = mock(ChatClientRequest.class);
        StreamAdvisorChain chain = mock(StreamAdvisorChain.class);

        ChatClientResponse first = response("**加", "trace-1");
        ChatClientResponse second = response("粗**后面", "trace-1");
        ChatClientResponse third = response("`co", "trace-1");
        ChatClientResponse fourth = response("de`", "trace-1");
        when(chain.nextStream(any())).thenReturn(Flux.just(first, second, third, fourth));

        MarkdownCleanAdvisor advisor = new MarkdownCleanAdvisor();
        List<ChatClientResponse> results = advisor.adviseStream(request, chain).collectList().block();

        String text = results.stream()
                .map(r -> r.chatResponse().getResult().getOutput().getText())
                .reduce("", String::concat);
        assertEquals("加粗后面code", text);
        for (ChatClientResponse result : results) {
            assertEquals("trace-1", result.context().get("traceId"));
        }
    }

    @Test
    void skipsFragmentsCleanedToEmpty() {
        ChatClientRequest request = mock(ChatClientRequest.class);
        StreamAdvisorChain chain = mock(StreamAdvisorChain.class);
        when(chain.nextStream(any())).thenReturn(Flux.just(
                response("---\n", "t"),
                response("**加粗**", "t")
        ));

        MarkdownCleanAdvisor advisor = new MarkdownCleanAdvisor();
        List<ChatClientResponse> results = advisor.adviseStream(request, chain).collectList().block();

        assertEquals(1, results.size());
        assertEquals("加粗", results.get(0).chatResponse().getResult().getOutput().getText());
    }

    @Test
    void stateIsIndependentPerSubscription() {
        ChatClientRequest request = mock(ChatClientRequest.class);
        StreamAdvisorChain chain = mock(StreamAdvisorChain.class);
        when(chain.nextStream(any())).thenReturn(Flux.just(response("**加", "t"), response("粗**", "t")));

        MarkdownCleanAdvisor advisor = new MarkdownCleanAdvisor();
        Flux<ChatClientResponse> stream = advisor.adviseStream(request, chain);
        for (int i = 0; i < 2; i++) {
            String text = stream.collectList().block().stream()
                    .map(r -> r.chatResponse().getResult().getOutput().getText())
                    .reduce("", String::concat);
            assertEquals("加粗", text);
        }
    }

    private static ChatClientResponse response(String text, String traceId) {
        ChatResponse chatResponse = new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
        return ChatClientResponse.builder()
                .chatResponse(chatResponse)
                .context(Map.of("traceId", traceId))
                .build();
    }
}