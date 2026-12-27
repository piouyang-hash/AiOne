package org.myfx.controls.aione.ConnectService.netty;

import io.jsonwebtoken.Claims;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.myfx.controls.aione.ConnectService.common.WebSocketConstants;
import org.myfx.controls.aione.ConnectService.dto.WebSocketMessage;
import org.myfx.controls.aione.ConnectService.service.UserStatusService;
import org.myfx.controls.aione.ConnectService.utils.ChannelManager;
import org.myfx.controls.aione.ConnectService.utils.UserStatusRedisUtil;
import org.myfx.controls.aione.ServiceCommon.exception.AuthException;
import org.myfx.controls.aione.ServiceCommon.serviceEnum.AppTypeEnum;
import org.myfx.controls.aione.ServiceCommon.serviceEnum.JwtTokenType;
import org.myfx.controls.aione.ServiceCommon.utils.JwtTokenBlacklistService;
import org.myfx.controls.aione.ServiceCommon.utils.JwtTokenUtil;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/**
 * 长连接业务处理器：处理用户连接绑定
 */
@Slf4j
@Component
@Scope("prototype")
@RequiredArgsConstructor
public class ConnectHandler extends ChannelInboundHandlerAdapter {

    private final ChannelManager channelManager;
    private final UserStatusRedisUtil redisUtil;
    private final UserStatusService userStatusService;
    private final JwtTokenUtil jwtTokenUtil;
    private final JwtTokenBlacklistService jwtTokenBlacklistService;

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) {
        // 1. 统一解析WS消息（简化：提取核心逻辑）
        String message = parseWsMessage(msg);
        if (StringUtils.isBlank(message)) return;

        // 2. 处理绑定消息（bind|accessToken|appName）
        if (message.startsWith("bind|")) {
            handleBindMessage(ctx, message);
            return;
        }

        // 3. 非绑定消息，交给下一个处理器
        ctx.fireChannelRead(msg);
    }

    /**
     * 统一解析WebSocket消息（简化重复代码）
     */
    private String parseWsMessage(Object msg) {
        if (msg instanceof TextWebSocketFrame) {
            return ((TextWebSocketFrame) msg).text().trim();
        }
        return msg.toString().trim();
    }

    /**
     * 绑定消息处理逻辑（复用 JwtCheckAspect 同一套 AccessToken 校验规则）
     * 协议：bind|accessToken|appName
     * 注意：userId 只能从已验签的 JWT 中解析，绝不信任客户端传入的 userId。
     */
    private void handleBindMessage(ChannelHandlerContext ctx, String message) {
        try {
            String[] parts = message.split(WebSocketConstants.MSG_SEPARATOR);
            if (parts.length != 3) {
                rejectBind(ctx, "绑定失败：格式错误，正确格式：bind|访问令牌|应用名称", null);
                return;
            }

            String accessToken = parts[1];
            AppTypeEnum appName = AppTypeEnum.valueOf(parts[2]);

            // 1. 黑名单校验（与 JwtCheckAspect 保持一致）
            if (jwtTokenBlacklistService.isRevoked(accessToken)) {
                throw new AuthException(AuthException.AuthError.TOKEN_REVOKED);
            }

            // 2. 验签 + 过期校验（复用 JwtTokenUtil，仅接受 AccessToken）
            Claims claims = jwtTokenUtil.extractClaimsByTokenType(accessToken, JwtTokenType.ACCESS);
            String actualTokenType = claims.get("token_type", String.class);
            if (!JwtTokenType.ACCESS.getType().equals(actualTokenType)) {
                throw new AuthException(AuthException.AuthError.REQUIRE_ACCESS_TOKEN);
            }

            // 3. 从可信 Claims 中取 userId / appType
            Integer userId = claims.get("id", Integer.class);
            if (userId == null) {
                throw new AuthException(AuthException.AuthError.OTHER, "Token缺少用户ID");
            }
            String tokenAppType = claims.get("appType", String.class);
            if (StringUtils.isNotBlank(tokenAppType) && !appName.name().equals(tokenAppType)) {
                rejectBind(ctx, "绑定失败：令牌应用类型不匹配", null);
                return;
            }

            // 4. 已绑定通道禁止改绑到另一个用户：
            // 否则 ChannelManager 中旧用户的映射仍指向当前通道，旧用户的消息会推给新用户。
            Integer boundUserId = ctx.channel().attr(WebSocketConstants.USER_ID_KEY).get();
            if (boundUserId != null) {
                if (boundUserId.equals(userId)) {
                    ctx.writeAndFlush(WebSocketMessage.heartbeat("绑定成功"));
                    return;
                }
                rejectBind(ctx, "绑定失败：当前连接已绑定其他用户", null);
                return;
            }

            ctx.channel().attr(WebSocketConstants.USER_ID_KEY).set(userId);
            ctx.channel().attr(WebSocketConstants.APP_NAME_KEY).set(String.valueOf(appName));

            channelManager.bind(userId, ctx.channel());
            redisUtil.bindChannel(userId, appName, ctx.channel().id().asLongText());

            String realIp = ctx.channel().remoteAddress().toString()
                    .replace("/", "").split(":")[0];
            String userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/120.0 WebSocket";

            userStatusService.buildLoginUserStatusAndInitWsConnect(
                    userId, appName, realIp, userAgent
            );

            ctx.writeAndFlush(WebSocketMessage.heartbeat("绑定成功"));
            log.info("用户{}（应用：{}）WS令牌校验并绑定成功，通道ID：{}", userId, appName, ctx.channel().id());

        } catch (AuthException e) {
            rejectBind(ctx, "绑定失败：登录凭证无效或已过期，请重新登录", e);
        } catch (Exception e) {
            rejectBind(ctx, "绑定失败：" + e.getMessage(), e);
        }
    }

    /**
     * 绑定失败统一处理：返回错误提示后关闭连接，避免未认证连接继续占用资源。
     */
    private void rejectBind(ChannelHandlerContext ctx, String clientMsg, Exception e) {
        if (e != null) {
            log.warn("WS绑定失败：{}", clientMsg, e);
        } else {
            log.warn("WS绑定失败：{}", clientMsg);
        }
        ctx.writeAndFlush(WebSocketMessage.heartbeat(clientMsg))
                .addListener(ChannelFutureListener.CLOSE);
    }

    /**
     * 统一发送错误响应（简化重复代码）
     */
    private void sendErrorResponse(ChannelHandlerContext ctx, String msg) {
        ctx.writeAndFlush(new TextWebSocketFrame("error: " + msg));
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        log.error("长连接异常", cause);
        channelManager.unbind(ctx.channel());
        ctx.close();
    }
}