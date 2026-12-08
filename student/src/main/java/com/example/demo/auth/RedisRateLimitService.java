package com.example.demo.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/**
 * Redis-backed fixed-window counter. INCR and first-write expiry are executed
 * atomically by Lua so concurrent API instances share one request counter.
 */
@Service
public class RedisRateLimitService implements RateLimitService {

    private static final String KEY_PREFIX = "student-api:rate-limit:auth:";
    private static final DefaultRedisScript<Long> INCREMENT_SCRIPT = new DefaultRedisScript<>(
            "local current = redis.call('INCR', KEYS[1]); "
                    + "if current == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]); end; "
                    + "return current;",
            Long.class);

    private final StringRedisTemplate redisTemplate;

    public RedisRateLimitService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public long consume(String clientAddress, String endpoint, long windowMs) {
        if (windowMs < 1) {
            throw new IllegalArgumentException("Rate limit window must be positive");
        }
        String safeClientHash = sha256(clientAddress == null ? "unknown" : clientAddress);
        String key = KEY_PREFIX + safeClientHash + ":" + endpoint.replaceAll("[^A-Za-z0-9_-]", "_");
        Long count = redisTemplate.execute(
                INCREMENT_SCRIPT,
                Collections.singletonList(key),
                String.valueOf(windowMs));
        if (count == null) {
            throw new IllegalStateException("Redis did not return a rate-limit counter");
        }
        return count;
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
