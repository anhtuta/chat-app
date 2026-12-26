package com.hello.chatapp.service;

import com.hello.chatapp.exception.TooManyRequestsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * Fixed-window request limits, counted in Redis so that all app instances share them.
 */
@Service
public class RateLimitService {

    private static final Logger logger = LoggerFactory.getLogger(RateLimitService.class);
    private static final String REDIS_KEY_PREFIX = "rate-limit:";

    /** Counts and sets the expiry in one step, so a crash in between can't leave a counter that never expires. */
    private static final RedisScript<Long> INCREMENT_WITH_EXPIRY = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return count
            """, Long.class);

    private final StringRedisTemplate redisTemplate;

    public RateLimitService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * Counts one request. Lets it through if Redis is unavailable.
     *
     * @param action what is limited, e.g. {@code join-link-preview}
     * @param caller who is limited, e.g. an IP address
     * @throws TooManyRequestsException when the caller already made {@code maxRequests} in the current window
     */
    public void check(String action, String caller, int maxRequests, Duration window) {
        Long count;
        try {
            count = redisTemplate.execute(
                    INCREMENT_WITH_EXPIRY,
                    List.of(REDIS_KEY_PREFIX + action + ":" + caller),
                    String.valueOf(window.toMillis()));
        } catch (Exception e) {
            logger.warn("Failed to check the rate limit for action={}, allowing the request", action, e);
            return;
        }
        if (count != null && count > maxRequests) {
            throw new TooManyRequestsException("Too many requests. Please try again in a moment.");
        }
    }
}
