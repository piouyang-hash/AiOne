package org.myfx.controls.aione.ServiceCommon.utils;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Redis 滑动窗口限流器。
 * 语义：任意连续 windowSeconds 秒内，最多允许 maxCount 次请求。
 * 用 ZSET 记录窗口内的请求时间戳，Lua 脚本保证清理、计数、写入是原子的。
 */
@Component
@RequiredArgsConstructor
public class RedisRateLimiter {

    public record Result(boolean allowed, long retryAfterSeconds) {
    }

    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript<List> SLIDING_WINDOW_SCRIPT = new DefaultRedisScript<>(
            "local key = KEYS[1] " +
                    "local now = tonumber(ARGV[1]) " +
                    "local windowMs = tonumber(ARGV[2]) " +
                    "local limit = tonumber(ARGV[3]) " +
                    "local member = ARGV[4] " +
                    "local windowStart = now - windowMs " +
                    "redis.call('ZREMRANGEBYSCORE', key, '-inf', windowStart) " +
                    "local count = redis.call('ZCARD', key) " +
                    "if count < limit then " +
                    "  redis.call('ZADD', key, now, member) " +
                    "  redis.call('PEXPIRE', key, windowMs) " +
                    "  return {1, 0} " +
                    "end " +
                    "local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES') " +
                    "local retryMs = windowMs " +
                    "if oldest[2] then retryMs = tonumber(oldest[2]) + windowMs - now end " +
                    "if retryMs < 1 then retryMs = 1 end " +
                    "return {0, math.ceil(retryMs / 1000)}",
            List.class
    );

    private final StringRedisTemplate stringRedisTemplate;

    // 全局限流开关：false 时所有 @RateLimit / @UserIdRateLimit 直接放行
    @Value("${rate-limit.enabled:true}")
    private boolean enabled = true;

    // 全局次数倍率：所有接口的 maxCount 统一乘以该值，改这一处即可全站生效
    @Value("${rate-limit.max-count-multiplier:1}")
    private int maxCountMultiplier = 1;

    /**
     * 计算应用全局倍率后的实际限流次数。
     */
    public int effectiveMaxCount(int maxCount) {
        long multiplied = (long) maxCount * Math.max(1, maxCountMultiplier);
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1L, multiplied));
    }

    /**
     * 尝试占用一个名额。
     *
     * @param key           限流 key
     * @param maxCount      窗口内最大请求次数
     * @param windowSeconds 窗口长度（秒）
     * @return allowed=是否放行；retryAfterSeconds=被拦时还需等待多少秒
     */
    @SuppressWarnings("unchecked")
    public Result tryAcquire(String key, int maxCount, int windowSeconds) {
        if (!enabled) {
            return new Result(true, 0);
        }
        int effectiveMaxCount = effectiveMaxCount(maxCount);
        long now = System.currentTimeMillis();
        long windowMs = windowSeconds * 1000L;
        // 每个请求用唯一 member，时间戳相同的并发请求也不会互相覆盖
        String member = now + "-" + UUID.randomUUID();

        List<Object> result = stringRedisTemplate.execute(
                SLIDING_WINDOW_SCRIPT,
                List.of(key),
                String.valueOf(now),
                String.valueOf(windowMs),
                String.valueOf(effectiveMaxCount),
                member
        );

        if (result == null || result.size() < 2) {
            // 脚本返回异常时保守放行，避免限流组件本身阻断业务
            return new Result(true, 0);
        }
        long allowedFlag = toLong(result.get(0));
        long retryAfter = toLong(result.get(1));
        return new Result(allowedFlag == 1L, retryAfter);
    }

    private long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}