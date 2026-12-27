package org.myfx.controls.aione.AiService.controller;

import cn.hutool.core.bean.BeanUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.AiService.common.ai_chat_db.AiChatSystemSessionEnum;
import org.myfx.controls.aione.AiService.entity.ai_chat_db.AiChatSession;
import org.myfx.controls.aione.AiService.service.base.ai_chat_db.AiChatSessionService;
import org.myfx.controls.aione.AiService.vo.AiChatSessionVO;
import org.myfx.controls.aione.ServiceCommon.AppResponse;
import org.myfx.controls.aione.ServiceCommon.SwaggerResponseConstants;
import org.myfx.controls.aione.ServiceCommon.annotation.AiAppCors;
import org.myfx.controls.aione.ServiceCommon.annotation.CheckJwt;
import org.myfx.controls.aione.ServiceCommon.annotation.RateLimit;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * AI对话会话控制器
 * 负责会话列表查询、置顶、删除等操作
 */
@RestController
@RequestMapping("/ai/chat/session")
@Tag(name = "AI对话会话接口", description = "AI对话会话的查询、置顶、删除等操作")
@RequiredArgsConstructor
@AiAppCors
@Slf4j
public class AiChatSessionController {

    private final AiChatSessionService aiChatSessionService;

    /**
     * 查询当前登录用户的系统级会话（纯查询，不创建、不切换活跃会话）
     */
    @Operation(
            summary = "查询系统级会话",
            description = """
                    查询当前登录用户的系统级会话：
                    1. 登录态接口，需携带有效的JWT Token；
                    2. 自动从登录上下文获取用户ID，无需传入；
                    3. 只查询该用户唯一的系统会话，不区分其当前是否活跃；
                    4. 不新建系统会话，也不修改当前活跃会话。
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @GetMapping("/system")
    @CheckJwt
    @RateLimit(seconds = 60, maxCount = 20)
    @SwaggerResponseConstants.Api500
    @SwaggerResponseConstants.Api400
    @SwaggerResponseConstants.Api401
    public AppResponse<AiChatSessionVO> getSystemSession() {
        AiChatSession systemSession = aiChatSessionService.getSystemSession();
        AiChatSessionVO vo = BeanUtil.copyProperties(systemSession, AiChatSessionVO.class);
        return AppResponse.success(vo, "系统级会话查询成功");
    }

    /**
     * 清空当前登录用户的活跃会话状态（登录后进入空白新对话页使用）
     */
    @Operation(
            summary = "清空当前活跃会话",
            description = """
                    登录后进入空白新对话页时调用：
                    1. 登录态接口，需携带有效的JWT Token；
                    2. 将当前用户所有会话置为 CLOSED；
                    3. 不创建新会话，不选中任何会话；
                    4. 用户发送第一条消息时再由消息链路创建并激活新会话。
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @PostMapping("/active/clear")
    @CheckJwt
    @RateLimit(seconds = 60, maxCount = 20)
    @SwaggerResponseConstants.Api500
    @SwaggerResponseConstants.Api400
    @SwaggerResponseConstants.Api401
    public AppResponse<Integer> clearActiveSessions() {
        int affectedRows = aiChatSessionService.clearActiveSessions();
        return AppResponse.success(affectedRows, "活跃会话状态已清空");
    }

    /**
     * 切换当前活跃会话（按会话UUID）
     */
    @Operation(
            summary = "切换当前活跃会话",
            description = """
                    将指定会话切换为当前唯一活跃会话：
                    1. 登录态接口，需携带有效的JWT Token；
                    2. 会话UUID通过路径参数传入；
                    3. 自动关联当前登录用户，仅能操作自己的会话；
                    4. 切换后其他会话关闭，仅保留目标会话 ACTIVE。
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @PostMapping("/{sessionUuid}/activate")
    @CheckJwt
    @RateLimit(seconds = 60, maxCount = 20)
    @SwaggerResponseConstants.Api500
    @SwaggerResponseConstants.Api400
    @SwaggerResponseConstants.Api401
    public AppResponse<AiChatSessionVO> activateSession(
            @Parameter(description = "对话会话UUID", required = true, example = "550e8400-e29b-41d4-a716-446655440000")
            @PathVariable String sessionUuid
    ) {
        AiChatSession activeSession = aiChatSessionService.activateSessionByUuid(sessionUuid);
        AiChatSessionVO vo = BeanUtil.copyProperties(activeSession, AiChatSessionVO.class);
        return AppResponse.success(vo, "会话激活成功");
    }

    /**
     * 查询当前登录用户的所有未删除对话（正常会话列表）
     */
    @Operation(
            summary = "查询当前登录用户的所有正常对话",
            description = """
                    查询当前登录用户下所有未删除的AI对话会话：
                    1. 登录态接口，需携带有效的JWT Token；
                    2. 自动从登录上下文获取用户ID，无需传入；
                    3. 按创建时间倒序返回；
                    4. 接口1分钟内最多调用20次，防止高频查询；
                    5. 返回结果包含lastMessageContent字段（会话最后一条消息内容），供前端预览展示。
                    """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @GetMapping("/sessions/normal")
    @CheckJwt // JWT登录校验（复用现有注解）
    @RateLimit(seconds = 60, maxCount = 20) // 限流规则和现有接口一致
    @SwaggerResponseConstants.Api500
    @SwaggerResponseConstants.Api400
    @SwaggerResponseConstants.Api401
    public AppResponse<List<AiChatSessionVO>> listUserNormalSessions() {
        // 1. 调用Service层查询未删除会话（实体列表）
        List<AiChatSession> sessionList = aiChatSessionService.listUserAllNormalSessions();

        // 2. 工具类批量转换：实体列表 → VO列表（自动携带lastMessageContent字段）
        List<AiChatSessionVO> voList = BeanUtil.copyToList(sessionList, AiChatSessionVO.class);

        // 3. 返回VO列表（VO中包含lastMessageContent，供前端预览消息）
        return AppResponse.success(voList, "正常对话会话查询成功");
    }

    /**
     * 置顶会话（仅传sessionUuid，自动关联当前登录用户）
     */
    @Operation(
            summary = "置顶对话会话",
            description = """
        置顶指定AI对话会话：
        1. 登录态接口，需携带有效的JWT Token；
        2. 会话UUID通过路径参数传入；
        3. 自动关联当前登录用户，仅能操作自己的会话；
        4. 接口1分钟内最多调用5次，防止高频操作。
        """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @PostMapping("/{sessionUuid}/top")
    @CheckJwt
    @RateLimit(seconds = 60, maxCount = 5)
    @SwaggerResponseConstants.Api500
    @SwaggerResponseConstants.Api400
    @SwaggerResponseConstants.Api401
    public AppResponse<Void> topSession(
            @Parameter(description = "对话会话UUID", required = true, example = "550e8400-e29b-41d4-a716-446655440000")
            @PathVariable String sessionUuid
    ) {
        // 从UUID获取会话ID，校验结果
        AppResponse<Long> sessionIdResp = getSessionIdFromUuid(sessionUuid);
        // 校验响应码：非200直接返回错误
        if (!sessionIdResp.getCode().equals(200)) {
            return AppResponse.error(sessionIdResp.getCode(), sessionIdResp.getMessage(), null);
        }
        aiChatSessionService.topSession(sessionIdResp.getData());
        return AppResponse.success(null, "会话置顶成功");
    }

    /**
     * 取消置顶会话（仅传sessionUuid，自动关联当前登录用户）
     */
    @Operation(
            summary = "取消置顶对话会话",
            description = """
        取消置顶指定AI对话会话：
        1. 登录态接口，需携带有效的JWT Token；
        2. 会话UUID通过路径参数传入；
        3. 自动关联当前登录用户，仅能操作自己的会话；
        4. 接口1分钟内最多调用5次，防止高频操作。
        """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @PostMapping("/{sessionUuid}/untop")
    @CheckJwt
    @RateLimit(seconds = 60, maxCount = 5)
    @SwaggerResponseConstants.Api500
    @SwaggerResponseConstants.Api400
    @SwaggerResponseConstants.Api401
    public AppResponse<Void> untopSession(
            @Parameter(description = "对话会话UUID", required = true, example = "550e8400-e29b-41d4-a716-446655440000")
            @PathVariable String sessionUuid
    ) {
        // 从UUID获取会话ID，校验结果
        AppResponse<Long> sessionIdResp = getSessionIdFromUuid(sessionUuid);
        // 校验响应码：非200直接返回错误
        if (!sessionIdResp.getCode().equals(200)) {
            return AppResponse.error(sessionIdResp.getCode(), sessionIdResp.getMessage(), null);
        }
        aiChatSessionService.untopSession(sessionIdResp.getData());
        return AppResponse.success(null, "会话取消置顶成功");
    }

    /**
     * 删除会话（仅传sessionUuid，自动关联当前登录用户）
     */
    @Operation(
            summary = "删除对话会话（物理删除）",
            description = """
        删除指定AI对话会话（物理删除，删除后不可恢复）：
        1. 登录态接口，需携带有效的JWT Token；
        2. 会话UUID通过路径参数传入；
        3. 自动关联当前登录用户，仅能删除自己的会话；
        4. 会话及其关联消息、系统提示词、关键词会一并删除；
        5. 接口1分钟内最多调用5次，防止高频操作。
        """,
            security = @SecurityRequirement(name = "bearerAuth")
    )
    @PostMapping("/{sessionUuid}/delete")
    @CheckJwt
    @RateLimit(seconds = 60, maxCount = 5)
    @SwaggerResponseConstants.Api500
    @SwaggerResponseConstants.Api400
    @SwaggerResponseConstants.Api401
    public AppResponse<Void> deleteSession(
            @Parameter(description = "对话会话UUID", required = true, example = "550e8400-e29b-41d4-a716-446655440000")
            @PathVariable String sessionUuid
    ) {
        // 从UUID获取会话ID，校验结果
        AppResponse<Long> sessionIdResp = getSessionIdFromUuid(sessionUuid);
        // 校验响应码：非200直接返回错误
        if (!sessionIdResp.getCode().equals(200)) {
            return AppResponse.error(sessionIdResp.getCode(), sessionIdResp.getMessage(), null);
        }
        AiChatSession targetSession = aiChatSessionService.getChatSessionBySessionId(sessionIdResp.getData());
        if (targetSession != null
                && AiChatSystemSessionEnum.SYSTEM.equals(targetSession.getIsSystemSession())) {
            return AppResponse.error(400, "系统会话不可删除", null);
        }
        aiChatSessionService.deleteSession(sessionIdResp.getData());
        return AppResponse.success(null, "会话删除成功");
    }

    /**
     * 通用工具：从 sessionUuid 获取 sessionId，统一异常处理 + 标准返回体
     */
    private AppResponse<Long> getSessionIdFromUuid(String sessionUuid) {
        // 1. 基础参数校验
        if (sessionUuid == null || sessionUuid.isBlank()) {
            return AppResponse.error(400, "会话UUID不能为空", null);
        }

        // 2. 通过UUID查询雪花ID
        Long sessionId;
        try {
            sessionId = aiChatSessionService.getSessionIdByUUID(sessionUuid);
        } catch (IllegalArgumentException e) {
            return AppResponse.error(400, e.getMessage(), null);
        }

        // 3. 校验会话是否存在
        if (sessionId == null) {
            return AppResponse.error(400, "会话不存在，sessionUuid=" + sessionUuid, null);
        }

        // 4. 正常返回 sessionId
        return AppResponse.success(sessionId,"转换成功");
    }
}