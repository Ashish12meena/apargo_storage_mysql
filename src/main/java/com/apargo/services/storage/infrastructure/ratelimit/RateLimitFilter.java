package com.apargo.services.storage.infrastructure.ratelimit;

import com.apargo.services.storage.api.error.ErrorResponseWriter;
import com.apargo.services.storage.api.security.BrandAssetOrgFilter;
import com.apargo.services.storage.api.security.ProfileImageUserFilter;
import com.apargo.services.storage.api.security.TenantContext;
import com.apargo.services.storage.api.security.TenantPrincipal;
import com.apargo.services.storage.application.port.out.RateLimiterPort;
import com.apargo.services.storage.common.constants.ApiPaths;
import com.apargo.services.storage.common.constants.HeaderNames;
import com.apargo.services.storage.common.context.RequestContext;
import com.apargo.services.storage.common.context.RequestContextData;
import com.apargo.services.storage.common.error.ErrorCode;
import com.apargo.services.storage.config.properties.RateLimitProperties;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

/**
 * Limits requests per project, and uploads per project and per user. Runs after authentication, so the
 * limits key on the resolved tenant; a request without one falls back to a bucket per IP.
 *
 * <p>Never keyed on the calling service: every tenant arrives through the same few services.
 *
 * <p>Ordering lives in {@code SecurityConfig}: an {@code @Order} on a filter registered there is ignored.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private static final RateLimiterPort.Limit FALLBACK =
            new RateLimiterPort.Limit(100, 100, Duration.ofMinutes(1));

    private static final String UPLOAD_RULE = "upload-per-project";
    private static final String USER_UPLOAD_RULE = "upload-per-user";

    private final RateLimiterPort limiter;
    private final RateLimitProperties properties;
    private final ErrorResponseWriter errorWriter;
    private final MeterRegistry meters;

    public RateLimitFilter(RateLimiterPort limiter, RateLimitProperties properties,
                           ErrorResponseWriter errorWriter, MeterRegistry meters) {
        this.limiter = limiter;
        this.properties = properties;
        this.errorWriter = errorWriter;
        this.meters = meters;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Batch upload is not rate limited: one upstream service submits it on behalf of every tenant, and the
        // only identity it carries is that service's client id, so all tenants would share one bucket. The file
        // count and request size limits bound it instead.
        String path = request.getRequestURI();
        // Public profile and brand images arrive through the gateway, so every viewer has the gateway's IP here and
        // would share one bucket. The gateway limits them per real client IP.
        return path.startsWith("/actuator") || path.startsWith(ApiPaths.MEDIA_UPLOAD_BATCH)
                || (ProfileImageUserFilter.covers(path) && ProfileImageUserFilter.isRead(request))
                || BrandAssetOrgFilter.coversPublic(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        if (!properties.enabled()) {
            chain.doFilter(request, response);
            return;
        }
        String ruleName = resolveRule(request);
        String user = UPLOAD_RULE.equals(ruleName) ? actingUser() : null;
        // The user's own bucket first, so that one user over the limit does not use up the project's.
        if (user != null && !consume("u:" + user + ":" + USER_UPLOAD_RULE, USER_UPLOAD_RULE, request, response)) {
            return;
        }
        if (consume(resolveKey(request, ruleName), ruleName, request, response)) {
            chain.doFilter(request, response);
        }
    }

    /** False when the request was over the limit and has been answered with 429. */
    private boolean consume(String key, String ruleName, HttpServletRequest request,
                            HttpServletResponse response) throws IOException {
        RateLimiterPort.Decision decision =
                limiter.tryConsume(key, 1, toLimit(properties.rule(ruleName, null)));

        response.setHeader(HeaderNames.RATELIMIT_LIMIT, String.valueOf(decision.limit()));
        response.setHeader(HeaderNames.RATELIMIT_REMAINING, String.valueOf(Math.max(0, decision.remaining())));

        if (!decision.allowed()) {
            long retryAfterSeconds = Math.max(1, decision.retryAfter().toSeconds());
            response.setHeader(HeaderNames.RETRY_AFTER, String.valueOf(retryAfterSeconds));
            response.setHeader(HeaderNames.RATELIMIT_RESET, String.valueOf(retryAfterSeconds));
            meters.counter("storage.ratelimit.rejected", "rule", ruleName).increment();
            errorWriter.write(request, response, ErrorCode.RATE_LIMITED);
        }
        return decision.allowed();
    }

    /** {@code X-User-Id}; null when a service acts on its own. */
    private static String actingUser() {
        RequestContextData context = RequestContext.get();
        return context == null ? null : context.userId();
    }

    private RateLimiterPort.Limit toLimit(RateLimitProperties.Rule rule) {
        return rule == null ? FALLBACK
                : new RateLimiterPort.Limit(rule.capacity(), rule.refillTokens(), rule.refillPeriod());
    }

    private String resolveRule(HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        if (ProfileImageUserFilter.covers(path)) {
            return "DELETE".equals(method) ? "profile-image-delete-per-user" : "profile-image-upload-per-user";
        }
        if (BrandAssetOrgFilter.covers(path)) {
            return "DELETE".equals(method) ? "brand-asset-delete-per-org" : "brand-asset-upload-per-org";
        }
        if (path.startsWith(ApiPaths.MEDIA_SERVE)) {
            return "serve-per-project";
        }
        // No branch for /media/upload/batch: it never reaches here, because
        // shouldNotFilter exempts it. Note the ordering hazard if that is ever
        // reversed — /api/v1/media/upload/batch starts with /api/v1/media/upload,
        // so it would silently fall into the upload limit and a twenty-file batch
        // would spend a single token.
        if (path.startsWith(ApiPaths.MEDIA + "/upload") || path.startsWith(ApiPaths.MEDIA + "/uploads")) {
            return UPLOAD_RULE;
        }
        if ("GET".equals(method)) {
            return "read-per-project";
        }
        return "read-per-project";
    }

    /**
     * Keys on the resolved tenant where available, otherwise on the TCP peer address. {@code X-Forwarded-For}
     * is not read: a caller could forge it to get a fresh bucket.
     */
    private String resolveKey(HttpServletRequest request, String ruleName) {
        if (request.getAttribute(ProfileImageUserFilter.USER_ID) instanceof Long userId) {
            return "u:" + userId + ":" + ruleName;
        }
        if (request.getAttribute(BrandAssetOrgFilter.ORG_ID) instanceof Long orgId) {
            return "o:" + orgId + ":" + ruleName;
        }
        TenantPrincipal principal = TenantContext.getOrNull();
        if (principal == null) {
            var ctx = RequestContext.get();
            String ip = ctx == null ? request.getRemoteAddr() : ctx.clientIp();
            return "anon:" + ip;
        }
        return "p:" + principal.orgId() + ":" + principal.projectId() + ":" + ruleName;
    }
}