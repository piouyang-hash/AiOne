package org.myfx.controls.aione.ServiceCommon.context;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.myfx.controls.aione.ServiceCommon.exception.AuthException;
import java.lang.ScopedValue;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;

@Slf4j
public final class RequestContext {

    // 1. 封装所有请求数据（包含你要的 methodName！）
    public record RequestContextData(
            String ip,
            String methodName,
            Map<String, String> headers
    ) {}

    // 2. 唯一ScopedValue
    private static final ScopedValue<RequestContextData> CONTEXT = ScopedValue.newInstance();

    private RequestContext() {}

    // ==================== AOP内部调用：绑定作用域 ====================
    public static ScopedValue.Carrier bind(RequestContextData data) {
        return ScopedValue.where(CONTEXT, data);
    }

    // ==================== 原有方法：完全兼容，一行不改 ====================
    public static String getToken() {
        String authorizationHeader = getHeader("Authorization");
        // 严格校验 Bearer 前缀，避免畸形请求头 substring 越界变成 500
        if (authorizationHeader == null
                || !authorizationHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new AuthException(AuthException.AuthError.MISSING_AUTH_HEADER);
        }
        String token = authorizationHeader.substring(7).trim();
        if (token.isEmpty()) {
            throw new AuthException(AuthException.AuthError.MISSING_AUTH_HEADER);
        }
        return token;
    }

    public static String getIp() {
        return CONTEXT.isBound() ? CONTEXT.get().ip() : null;
    }

    public static Map<String, String> getHeaders() {
        return CONTEXT.isBound() ? CONTEXT.get().headers() : null;
    }

    public static String getMethodName() {
        return CONTEXT.isBound() ? CONTEXT.get().methodName() : null;
    }

    public static String getHeader(String headerName) {
        if (!CONTEXT.isBound()) return null;
        Map<String, String> headers = CONTEXT.get().headers();
        String value = headers.get(headerName);
        if (value != null) return value;
        // HTTP/2 或部分客户端可能发送小写请求头名，这里做忽略大小写兜底
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(headerName)) {
                return entry.getValue();
            }
        }
        return null;
    }

    // ==================== 工具方法 ====================
    public static String getIpAddress(HttpServletRequest request) {
        // 只认 TCP 连接的真实来源 IP，不信任客户端可随意伪造的 X-Forwarded-For
        // 以后挂 Nginx 等可信代理时，再单独配置只读取可信代理写入的转发头
        return request.getRemoteAddr();
    }

    public static Map<String, String> getHeaders(HttpServletRequest request) {
        Map<String, String> headers = new HashMap<>();
        Enumeration<String> headerNames = request.getHeaderNames();
        while (headerNames.hasMoreElements()) {
            String name = headerNames.nextElement();
            headers.put(name, request.getHeader(name));
        }
        // 日志脱敏：认证信息、Cookie 等不能明文落日志
        Map<String, String> safeHeaders = new HashMap<>();
        headers.forEach((name, value) -> {
            if (isSensitiveHeader(name)) {
                safeHeaders.put(name, "***");
            } else {
                safeHeaders.put(name, value);
            }
        });
        log.info("请求头：{}", safeHeaders);
        return headers;
    }

    private static boolean isSensitiveHeader(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase();
        return lower.equals("authorization")
                || lower.equals("proxy-authorization")
                || lower.equals("cookie")
                || lower.equals("set-cookie")
                || lower.equals("x-api-key");
    }
}