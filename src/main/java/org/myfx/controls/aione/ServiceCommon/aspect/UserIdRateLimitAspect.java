package org.myfx.controls.aione.ServiceCommon.aspect;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.myfx.controls.aione.ServiceCommon.annotation.UserIdRateLimit;
import org.myfx.controls.aione.ServiceCommon.context.RequestContext;
import org.myfx.controls.aione.ServiceCommon.context.UserContext;
import org.myfx.controls.aione.ServiceCommon.utils.RedisRateLimiter;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;

/**
 * 用户ID限流切面
 * 核心：登录用户用 userId 精准限流 | 未登录用户用 IP 兜底
 * 执行顺序：在 JwtCheckAspect(Order=30) 之后执行
 * 底层使用 Redis 滑动窗口：任意连续 N 秒内最多允许 maxCount 次请求。
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
@Order(40)
public class UserIdRateLimitAspect {

    private final RedisRateLimiter redisRateLimiter;

    @Pointcut("@annotation(org.myfx.controls.aione.ServiceCommon.annotation.UserIdRateLimit)")
    public void userIdRateLimitPointcut() {
    }

    @Around("userIdRateLimitPointcut()")
    public Object rateLimitAround(ProceedingJoinPoint joinPoint) throws Throwable {
        // 1. 获取目标方法 + 限流注解
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        UserIdRateLimit rateLimit = method.getAnnotation(UserIdRateLimit.class);

        // 2. 核心：登录用户按 userId 限流，未登录用户降级为 IP
        Integer userId = UserContext.getUserId();
        String limitKey = userId != null
                ? "user:" + userId
                : "user:ip:" + RequestContext.getIp();

        // 3. Redis Key（类名 + 方法名，避免不同接口同名方法互相影响）
        String methodKey = signature.getDeclaringType().getSimpleName() + "." + method.getName();
        String redisKey = String.format("rateLimit:%s:%s", limitKey, methodKey);

        // 4. 滑动窗口限流；Redis 异常时放行，避免限流组件拖垮业务
        RedisRateLimiter.Result result;
        try {
            result = redisRateLimiter.tryAcquire(redisKey, rateLimit.maxCount(), rateLimit.seconds());
        } catch (Exception e) {
            log.error("用户ID限流 Redis 异常，本次请求放行，key={}", redisKey, e);
            return joinPoint.proceed();
        }

        // 5. 超限抛 429，由全局异常处理器转成统一 JSON
        if (!result.allowed()) {
            long retryAfter = Math.max(1, result.retryAfterSeconds());
            log.warn("用户ID限流触发！标识：{}，接口：{}，限制：{}秒内最多{}次",
                    limitKey, methodKey, rateLimit.seconds(), redisRateLimiter.effectiveMaxCount(rateLimit.maxCount()));
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    String.format("访问太频繁！请%d秒后再试", retryAfter)
            );
        }

        return joinPoint.proceed();
    }
}