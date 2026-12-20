package org.myfx.controls.aione.AiService.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.aiClient.AMTest.AiModelClient;
import org.myfx.controls.aione.AiService.aiClient.advisor.ConversationStoreAdvisor;
import org.myfx.controls.aione.AiService.aiClient.advisor.MySmartSplitterAdvisor;
import org.myfx.controls.aione.AiService.aiClient.advisor.test.AdvisorOne;
import org.myfx.controls.aione.AiService.aiClient.advisor.test.AdvisorThree;
import org.myfx.controls.aione.AiService.aiClient.advisor.test.AdvisorTwo;
import org.myfx.controls.aione.AiService.aiClient.advisor.test.FakeResponseDirectAdvisor;
import org.myfx.controls.aione.AiService.aiClient.business.StreamOutputInspectorAdvisor;
import org.myfx.controls.aione.AiService.aiClient.business.TokenCountingAdvisor;
import org.myfx.controls.aione.AiService.dto.AiChatDTO;
import org.myfx.controls.aione.AiService.dto.ChatChunkDTO;
import org.myfx.controls.aione.AiService.service.facade.FluxChatService;
import org.myfx.controls.aione.ServiceCommon.context.UserContext;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/ai/test")
@Tag(name = "AI测试接口", description = "Advisor链/分段/滑动窗口调试（不登录）")
@Slf4j
@RequiredArgsConstructor
public class AITestController {

    private final FluxChatService fluxChatService;
    private final AdvisorOne advisorOne;
    private final AdvisorTwo advisorTwo;
    private final AdvisorThree advisorThree;
    private final ConversationStoreAdvisor conversationStoreAdvisor;
    private final FakeResponseDirectAdvisor fakeResponseDirectAdvisor;
    private final StreamOutputInspectorAdvisor streamOutputInspectorAdvisor;
    private final TokenCountingAdvisor tokenCountingAdvisor;

    @Qualifier("streamTestChatClient")
    private final AiModelClient streamTestChatClient;

    private static final String TEST_SYSTEM = "你是一个测试助手，简洁回答。";

    @Operation(summary = "分段功能测试")
    @GetMapping("/split/{msg}")
    public Flux<String> testSplit(@PathVariable String msg) {
        return streamTestChatClient.getChatClient()
                .prompt().system(TEST_SYSTEM).user(msg)
                .advisors(spec -> {
                    spec.advisors(new MySmartSplitterAdvisor(20),
                            conversationStoreAdvisor, streamOutputInspectorAdvisor, tokenCountingAdvisor);
                    spec.param("userId", 10086);
                    spec.param("sessionId", 9876543210L);
                })
                .stream().content();
    }

    @Operation(summary = "Advisor 执行顺序测试")
    @GetMapping("/order/{msg}")
    public Flux<String> testOrder(@PathVariable String msg) {
        return streamTestChatClient.getChatClient()
                .prompt().system(TEST_SYSTEM).user(msg)
                .advisors(spec -> {
                    spec.advisors(advisorOne, advisorTwo, advisorThree,
                            fakeResponseDirectAdvisor, streamOutputInspectorAdvisor);
                    spec.param("userId", 10086);
                    spec.param("sessionId", 9876543210L);
                })
                .stream().content()
                .doOnError(e -> log.error("流式异常", e))
                .onErrorResume(e -> Flux.just("【系统拦截】" + e.getMessage()));
    }

    @Operation(summary = "同步 Advisor 顺序测试")
    @GetMapping("/order/sync/{msg}")
    public String testOrderSync(@PathVariable String msg) {
        return streamTestChatClient.getChatClient()
                .prompt().system(TEST_SYSTEM).user(msg)
                .advisors(spec -> {
                    spec.advisors(advisorOne, advisorTwo, advisorThree);
                    spec.param("userId", 10086);
                    spec.param("sessionId", 9876543210L);
                })
                .call().content();
    }

    @Operation(summary = "总结型滑动窗口测试")
    @GetMapping("/summary-sliding-window/{msg}")
    public Flux<ChatChunkDTO> testSummaryWindow(@PathVariable String msg) throws Exception {
        AiChatDTO dto = new AiChatDTO();
        dto.setMessage(msg);
        dto.setSessionUuid("3b9e4f9a-8346-4b0f-9d1e-8f7c6a5b4d3e");
        dto.setRoleId(1);
        return UserContext.callWithContext(
                new UserContext.UserContextData(10086, null, null),
                () -> fluxChatService.summarySlidingWindowChat(dto));
    }
}