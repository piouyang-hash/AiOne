package org.myfx.controls.aione.AiService.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.dto.AiChatDTO;
import org.myfx.controls.aione.AiService.dto.RegenerateChatDTO;
import org.myfx.controls.aione.AiService.service.facade.ChatTaskService;
import org.myfx.controls.aione.ServiceCommon.AppResponse;
import org.myfx.controls.aione.ServiceCommon.SwaggerResponseConstants;
import org.myfx.controls.aione.ServiceCommon.annotation.AiAppCors;
import org.myfx.controls.aione.ServiceCommon.annotation.CheckJwt;
import org.myfx.controls.aione.ServiceCommon.annotation.RateLimit;
import org.myfx.controls.aione.ServiceCommon.context.UserContext;
import org.myfx.controls.aione.ServiceCommon.utils.SnowflakeGenerator;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * AI 对话正式接口。
 * 仅保留当前前端使用的“提交异步流式任务”这一条回复链路，
 * 业务逻辑全部交给 ChatTaskService / FluxChatService。
 */
@RestController
@RequestMapping("/ai/chat")
@Tag(name = "AI对话接口", description = "发送AI对话消息")
@AiAppCors
@Slf4j
@RequiredArgsConstructor
public class AiChatController {

    private final ChatTaskService chatTaskService;

    @Operation(summary = "发送AI对话消息")
    @PostMapping("/send")
    @CheckJwt
    @RateLimit(seconds = 60, maxCount = 10)
    @SwaggerResponseConstants.Api500
    @SwaggerResponseConstants.Api400
    @SwaggerResponseConstants.Api401
    public Mono<AppResponse<String>> sendChatMessage(@Valid @RequestBody AiChatDTO aiChatDTO) {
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
        // 重新生成只能走 /regenerate，普通 /send 强制清理内部标记，防止客户端伪造
        aiChatDTO.setRegenerate(Boolean.FALSE);
        aiChatDTO.setRegenerateAssistantMessageId(null);
        aiChatDTO.setRegenerateParentMsgId(null);

        chatTaskService.addAiChatTaskToQueue(aiChatDTO);

        return Mono.just(AppResponse.success(
                sessionUuid + ":" + taskId + ":" + userMessageId,
                "消息已提交"));
    }

    @Operation(summary = "重新生成最后一轮AI回复")
    @PostMapping("/regenerate")
    @CheckJwt
    @RateLimit(seconds = 60, maxCount = 10)
    @SwaggerResponseConstants.Api500
    @SwaggerResponseConstants.Api400
    @SwaggerResponseConstants.Api401
    public Mono<AppResponse<String>> regenerateChatMessage(@RequestBody RegenerateChatDTO regenerateChatDTO) {
        String data = chatTaskService.addRegenerateTaskToQueue(regenerateChatDTO, UserContext.getUserId());
        return Mono.just(AppResponse.success(data, "重新生成任务已提交"));
    }
}