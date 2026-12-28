package com.apargo.services.storage.application.port.out;

import java.time.Duration;

/**
 * Rate limiting shared by every running copy.
 *
 * <p>FAILS OPEN when the backing store is unreachable: rejecting all traffic because the limiter is down
 * would turn a degradation into an outage.
 */
public interface RateLimiterPort {

    Decision tryConsume(String key, long tokens, Limit limit);

    record Limit(long capacity, long refillTokens, Duration refillPeriod) {
    }

    record Decision(boolean allowed, long limit, long remaining, Duration retryAfter, boolean degraded) {

        public static Decision allowedDegraded(long limit) {
            return new Decision(true, limit, limit, Duration.ZERO, true);
        }
    }
}
