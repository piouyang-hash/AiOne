package org.myfx.controls.aione.ServiceCommon.utils;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.concurrent.TimeUnit;

/**
 * JWT 黑名单统一入口。
 * 所有退出登录、刷新令牌和鉴权切面都必须使用同一套 key 规则：jwt:blacklist:<token>。
 */
@Component
@RequiredArgsConstructor
public class JwtTokenBlacklistService {

    private static final String KEY_PREFIX = "jwt:blacklist:";

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 将 token 加入黑名单，直到 token 自身过期。
     */
    public void revokeUntil(String token, Date expiration) {
        if (token == null || token.isBlank() || expiration == null) {
            return;
        }
        long ttlMillis = expiration.getTime() - System.currentTimeMillis();
        revoke(token, ttlMillis);
    }

    /**
     * 将 token 加入黑名单，指定剩余有效期（毫秒）。
     */
    public void revoke(String token, long ttlMillis) {
        if (token == null || token.isBlank() || ttlMillis <= 0) {
            return;
        }
        stringRedisTemplate.opsForValue().set(
                KEY_PREFIX + token,
                "revoked",
                ttlMillis,
                TimeUnit.MILLISECONDS
        );
    }

    /**
     * 判断 token 是否已被拉黑。
     */
    public boolean isRevoked(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(KEY_PREFIX + token));
    }
}