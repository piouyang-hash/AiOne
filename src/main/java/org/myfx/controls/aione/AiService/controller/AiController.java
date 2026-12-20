package org.myfx.controls.aione.AiService.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.dto.AiChatDTO;
import org.myfx.controls.aione.AiService.dto.StopAiChatDTO;
import org.myfx.controls.aione.AiService.service.facade.AiService;
import org.myfx.controls.aione.AiService.service.facade.ChatTaskService;
import org.myfx.controls.aione.AiService.service.facade.FluxChatService;
import org.myfx.controls.aione.ServiceCommon.AppResponse;
import org.myfx.controls.aione.ServiceCommon.SwaggerResponseConstants;
import org.myfx.controls.aione.ServiceCommon.annotation.AiAppCors;
import org.myfx.controls.aione.ServiceCommon.annotation.CheckJwt;
import org.myfx.controls.aione.ServiceCommon.annotation.RateLimit;
import org.myfx.controls.aione.ServiceCommon.context.UserContext;
import org.myfx.controls.aione.ServiceCommon.utils.SnowflakeGenerator;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * AI 对话正式接口
 * 职责：仅暴露 HTTP 接口，业务逻辑全部走 Service，不直接操作 Advisor / ChatClient
 */
@RestController
@RequestMapping("/ai")
@Tag(name = "AI对话接口", description = "AI对话相关接口（登录态/公共态）")
@AiAppCors
@Slf4j
@RequiredArgsConstructor
public class AiController {

    private final AiService aiService;
    private final FluxChatService fluxChatService;
    private final ChatTaskService chatTaskService;

    // ====================== 正式接口 ======================

    @Operation(summary = "登录态滑动窗口AI对话（关联用户记忆）")
    @PostMapping("/chat/sliding-window")
    @CheckJwt
    @RateLimit(seconds = 60, maxCount = 10)
    @SwaggerResponseConstants.Api500
    @SwaggerResponseConstants.Api400
    @SwaggerResponseConstants.Api401
    public Flux<org.myfx.controls.aione.AiService.dto.ChatChunkDTO> slidingWindowChat(
            @Valid @RequestBody AiChatDTO aiChatDTO) {
        return fluxChatService.summarySlidingWindowChat(aiChatDTO);
    }

    @Operation(summary = "停止AI流式对话")
    @PostMapping("/chat/stop")
    @CheckJwt
    @RateLimit(seconds = 10, maxCount = 5)
    public AppResponse<String> stopAiStreamChat(@Valid @RequestBody StopAiChatDTO dto) {
        chatTaskService.stopAiStreamChatTask(dto.getSessionUuid(), dto.getTaskId());
        return AppResponse.success(null, "AI流式对话已成功停止");
    }

    @Operation(summary = "登录态AI对话（关联用户记忆）")
    @PostMapping("/chat")
    @CheckJwt
    @RateLimit(seconds = 60, maxCount = 10)
    public AppResponse<String> pureChatWithMemory(@Valid @RequestBody AiChatDTO aiChatDTO) {
        String reply = aiService.respondToUserPureChatWithMemory(aiChatDTO.getMessage(), 1L);
        return AppResponse.success(reply, "AI对话回复成功");
    }

    @Operation(summary = "与主模型聊天（关联用户记忆）")
    @PostMapping("/main-model/chat")
    @CheckJwt
    @RateLimit(seconds = 60, maxCount = 10)
    public AppResponse<String> chatWithMainModel(@Valid @RequestBody AiChatDTO aiChatDTO) {
        String reply = aiService.chatWithMainModel(aiChatDTO.getMessage(), 1L);
        return AppResponse.success(reply, "请求已接收");
    }

    @Operation(summary = "公共AI对话（无登录）")
    @GetMapping("/public/chat")
    @RateLimit(seconds = 60, maxCount = 20)
    public AppResponse<String> publicChat(@RequestParam String msg) {
        String reply = aiService.handlePublicAiChat(msg);
        return AppResponse.success(reply, "公共对话回复成功");
    }

    @Operation(summary = "异步流式聊天任务（对齐正式格式）")
    @PostMapping("/chat/async-stream")
    @CheckJwt
    public Mono<AppResponse<String>> startAsyncStreamChat(@Valid @RequestBody AiChatDTO aiChatDTO) {
        String sessionUuid = aiChatDTO.getSessionUuid();
        String taskId = UUID.randomUUID().toString();
        Long userMessageId = aiChatDTO.getUserMessageId() != null
                ? aiChatDTO.getUserMessageId() : SnowflakeGenerator.generateId();
        aiChatDTO.setTaskId(taskId);
        aiChatDTO.setUserMessageId(userMessageId);
        if (aiChatDTO.getUserSendTimestamp() == null) {
            aiChatDTO.setUserSendTimestamp(System.currentTimeMillis());
        }
        aiChatDTO.setUserId(UserContext.getUserId());
        aiChatDTO.setIsActiveMessage(Boolean.FALSE);
        chatTaskService.addAiChatTaskToQueue(aiChatDTO);
        return Mono.just(AppResponse.success(sessionUuid + ":" + taskId + ":" + userMessageId, "任务启动成功"));
    }
}
