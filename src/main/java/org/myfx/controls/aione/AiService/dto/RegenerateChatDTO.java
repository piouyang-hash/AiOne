package org.myfx.controls.aione.AiService.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 重新生成某一轮 AI 回复请求
 */
@Data
@Schema(description = "重新生成AI回复请求")
public class RegenerateChatDTO {

    @NotBlank(message = "会话UUID不能为空")
    @Schema(description = "会话UUID", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "3b9e4f9a-8346-4b0f-9d1e-8f7c6a5b4d3e")
    private String sessionUuid;

    @NotBlank(message = "AI消息ID不能为空")
    @Schema(description = "要重新生成的那条AI消息ID（字符串传，避免精度丢失）", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "1789234567890123457")
    private String assistantMessageId;
}