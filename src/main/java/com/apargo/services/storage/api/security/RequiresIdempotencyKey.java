package com.apargo.services.storage.api.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a create operation that must carry {@code X-Idempotency-Key}. Enforced by
 * {@link IdempotencyKeyInterceptor}; {@code IdempotencyGuard} does the replay.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresIdempotencyKey {
}
