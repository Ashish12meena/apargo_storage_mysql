package com.apargo.services.storage.common.constants;

/**
 * HTTP header names used across the service. Names shared with the other services are spelled exactly as
 * there; changing one is a cross-service change.
 */
public final class HeaderNames {

    private HeaderNames() {
    }

    public static final String AUTHORIZATION = "Authorization";

    /**
     * The ONLY request-tracking header. Received or generated, echoed on every
     * response, written to {@code meta.requestId}. {@code X-Trace-Id},
     * {@code X-Correlation-Id} and similar must not be used.
     */
    public static final String REQUEST_ID = "X-Request-Id";

    /** Stops a repeated create request from running twice. Required on uploads. */
    public static final String IDEMPOTENCY_KEY = "X-Idempotency-Key";

    /** Secret of the calling service (service-to-service calls). */
    public static final String INTERNAL_API_KEY = "X-Internal-Api-Key";

    /** Name of the calling service; checked against the client the key belongs to. */
    public static final String INTERNAL_CALLER = "X-Internal-Caller";

    /**
     * Tenant scope for the request. Read only after the caller is authenticated by API key (when that is
     * on). A client pinned to a fixed tenant ({@code security.clients[].fixed-org-id}) has them ignored.
     */
    public static final String ORG_ID = "X-Org-Id";

    /** @see #ORG_ID */
    public static final String PROJECT_ID = "X-Project-Id";

    /** User performing the action, when a user is acting. Logged, not trusted for authorisation. */
    public static final String USER_ID = "X-User-Id";

    /**
     * {@code overdraft} on {@code POST /api/v1/media/upload}: count the bytes against the
     * quota but do not refuse the upload when it is full. Honoured only for a caller holding
     * {@code quota:overdraft}; absent (or any other value) means the quota is enforced.
     */
    public static final String QUOTA_POLICY = "X-Quota-Policy";

    /** The one {@link #QUOTA_POLICY} value that changes anything. */
    public static final String QUOTA_POLICY_OVERDRAFT = "overdraft";

    public static final String RATELIMIT_LIMIT = "X-RateLimit-Limit";
    public static final String RATELIMIT_REMAINING = "X-RateLimit-Remaining";
    public static final String RATELIMIT_RESET = "X-RateLimit-Reset";
    public static final String RETRY_AFTER = "Retry-After";
}
