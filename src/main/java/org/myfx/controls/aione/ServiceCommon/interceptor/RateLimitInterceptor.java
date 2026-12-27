package org.myfx.controls.aione.ServiceCommon.interceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.myfx.controls.aione.ServiceCommon.annotation.RateLimit;
import org.myfx.controls.aione.ServiceCommon.context.RequestContext;
import org.myfx.controls.aione.ServiceCommon.utils.RedisRateLimiter;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * IP 维度接口限流。
 * 底层使用 Redis 滑动窗口：任意连续 N 秒内最多允许 maxCount 次请求。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimitInterceptor implements HandlerInterceptor {

    private final RedisRateLimiter redisRateLimiter;

    @Override
    public boolean preHandle(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull Object handler
    ) throws Exception
    {
        // 1. 先判断：当前请求的是不是“方法接口”（排除静态资源等）
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true; // 不是方法，直接放行
        }

        // 2. 从HandlerMethod中获取@RateLimit注解
        RateLimit rateLimit = handlerMethod.getMethodAnnotation(RateLimit.class);
        if (rateLimit == null) {
            return true; // 没贴注解，放行
        }

        // 3. 直接由 request 解析真实 IP（preHandle 阶段 RequestContext 尚未初始化）
        String ip = RequestContext.getIpAddress(request);

        // 4. 限流 key：类名 + 方法名，避免不同接口同名方法串桶
        String methodName = handlerMethod.getBeanType().getSimpleName() + "." + handlerMethod.getMethod().getName();
        String redisKey = String.format("rateLimit:ip:%s:%s", ip, methodName);

        // 5. 滑动窗口限流；Redis 不可用时放行，避免限流组件故障拖垮整个站点
        RedisRateLimiter.Result result;
        try {
            result = redisRateLimiter.tryAcquire(redisKey, rateLimit.maxCount(), rateLimit.seconds());
        } catch (Exception e) {
            log.error("IP 限流 Redis 异常，本次请求放行，key={}", redisKey, e);
            return true;
        }

        if (!result.allowed()) {
            long retryAfter = Math.max(1, result.retryAfterSeconds());
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retryAfter));
            response.setContentType("application/json;charset=UTF-8");
            String message = String.format("访问太频繁！请%d秒后再试", retryAfter);
            response.getWriter().write(String.format(
                    "{\"code\":429,\"data\":null,\"message\":\"%s\"}", message));
            return false;
        }

        return true;
    }
}