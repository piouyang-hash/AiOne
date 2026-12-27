package org.myfx.controls.aione.UserService.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 退出登录请求参数
 * refreshToken 为可选字段：携带时后端会把当前会话的 RefreshToken 一并拉黑，
 * 避免退出后还能用旧 RefreshToken 换取新 AccessToken。
 */
@Data
@Schema(title = "退出登录请求DTO", description = "退出登录时可选携带当前会话的RefreshToken")
public class LogoutDTO {

    @Schema(description = "当前会话的RefreshToken（可选，用于退出时一并吊销）")
    private String refreshToken;
}