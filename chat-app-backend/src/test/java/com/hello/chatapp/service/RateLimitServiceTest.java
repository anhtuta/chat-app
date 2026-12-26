package com.hello.chatapp.service;

import com.hello.chatapp.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.stubbing.OngoingStubbing;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The limit decision for a given Redis counter. The counting script itself needs a real Redis.
 */
class RateLimitServiceTest {

    private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
    private final RateLimitService rateLimitService = new RateLimitService(redisTemplate);

    /** The request that reaches the limit still passes. */
    @Test
    void check_atLimit_passes() {
        whenCounted().thenReturn(3L);

        assertThatCode(this::check).doesNotThrowAnyException();
    }

    /** The next one is refused. */
    @Test
    void check_overLimit_isRefused() {
        whenCounted().thenReturn(4L);

        assertThatThrownBy(this::check).isInstanceOf(TooManyRequestsException.class);
    }

    /** A Redis outage must not block requests. */
    @Test
    void check_redisDown_passes() {
        whenCounted().thenThrow(new RedisConnectionFailureException("down"));

        assertThatCode(this::check).doesNotThrowAnyException();
    }

    /** Stubs the counter for one action, caller and window. */
    private OngoingStubbing<Long> whenCounted() {
        return when(redisTemplate.execute(
                ArgumentMatchers.<RedisScript<Long>>any(), eq(List.of("rate-limit:preview:1.2.3.4")), eq("60000")));
    }

    /** Counts one request against a limit of 3 per minute. */
    private void check() {
        rateLimitService.check("preview", "1.2.3.4", 3, Duration.ofMinutes(1));
    }
}
