package com.apargo.services.storage.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code api.*}
 *
 * @param idempotencyKeyRequired  reject upload/create calls without {@code X-Idempotency-Key} (400
 *                                {@code IDEMPOTENCY_KEY_REQUIRED}); switch off only for local testing
 */
@ConfigurationProperties(prefix = "api")
public record ApiProperties(
        @DefaultValue("true") boolean idempotencyKeyRequired) {
}
