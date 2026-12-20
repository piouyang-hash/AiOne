package org.myfx.controls.aione.TgService.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * TG用户与ChatId关联实体
 */
@Data
@TableName("tg_user_chat_rel")
@Schema(description = "TG用户ChatId关联实体")
public class TgUserChatRel {

    @TableId(type = IdType.AUTO)
    @Schema(description = "主键ID", example = "1")
    private Long id;

    @Schema(description = "业务系统用户ID", example = "10001")
    private Integer userId;

    @Schema(description = "Telegram ChatId", example = "6123456789")
    private Long chatId;

    @Schema(description = "AI会话唯一UUID", example = "550e8400-e29b-41d4-a716-446655440000")
    private String sessionUuid;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;
}