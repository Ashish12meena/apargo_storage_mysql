package com.apargo.services.storage.common.context;

import java.time.Instant;

/**
 * Per-request ambient data. Deliberately excludes tenant identity, which lives in
 * {@code api.security.TenantPrincipal}.
 *
 * @param requestId value of {@code X-Request-Id}, received or generated; echoed on the response and in
 *                  {@code meta.requestId}
 * @param userId    value of {@code X-User-Id} when a user is acting; used in logs and as the audit actor
 */
public record RequestContextData(String requestId, String userId, String clientIp, Instant receivedAt) {
}
