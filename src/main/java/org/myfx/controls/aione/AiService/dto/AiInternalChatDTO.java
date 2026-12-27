package org.myfx.controls.aione.AiService.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * AI 主动消息统一内部入参。
 * 由 {@code AiScheduleChatService} 这一个内部业务入口接收，不再保留其他主动消息入口。
 */
@Data
public class AiInternalChatDTO {

    @NotNull(message = "用户ID不能为空")
    @Schema(description = "目标用户ID（内部调用直接传值）", example = "1001", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer userId;

    @Schema(description = "目标会话UUID；为空时自动使用该用户当前激活会话",
            example = "3b9e4f9a-8346-4b0f-9d1e-8f7c6a5b4d3e")
    private String sessionUuid;

    @Schema(description = "AI角色ID；为空时使用目标会话的roleId，仍为空则默认1", example = "1")
    private Integer roleId;

    @NotBlank(message = "主动消息任务书不能为空")
    @Schema(description = "交给模型的主动消息任务书，例如小世界 brief.situation / brief 文本",
            example = "清晨，豆包在家吃早饭；外面下雪，想顺嘴跟他提一句。")
    private String message;

    @Schema(description = "触发事件ID，用于幂等；同一eventId短时间内只提交一次",
            example = "evt-0009")
    private String eventId;

    @Schema(description = "触发来源，仅用于日志标记", example = "SIMULATOR")
    private String source;
}