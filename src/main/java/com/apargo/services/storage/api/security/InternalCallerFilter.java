package com.apargo.services.storage.api.security;

import com.apargo.services.storage.api.error.ErrorResponseWriter;
import com.apargo.services.storage.common.constants.ApiPaths;
import com.apargo.services.storage.common.constants.HeaderNames;
import com.apargo.services.storage.common.error.ErrorCode;
import com.apargo.services.storage.domain.shared.Actor;
import com.apargo.services.storage.domain.shared.TenantRef;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.apargo.services.storage.infrastructure.observability.RequestIdFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;

/**
 * Guards {@code /internal/**}: requires an API key whose client holds {@code quota:admin}, when
 * {@code security.api-key-enabled} is on. With it off, anyone who can reach the port can use these routes.
 *
 * <p>Ordering lives in {@code SecurityConfig}: an {@code @Order} on a filter registered there is ignored.
 */
@Slf4j
public class InternalCallerFilter extends OncePerRequestFilter {

    /** Placeholder tenant: internal calls name their target in the request body. */
    private static final TenantRef ADMIN_SCOPE = new TenantRef(1L, 1L);

    private final ApiKeyAuthenticator authenticator;
    private final ErrorResponseWriter errorWriter;
    private final MeterRegistry meters;

    public InternalCallerFilter(ApiKeyAuthenticator authenticator,
                                ErrorResponseWriter errorWriter, MeterRegistry meters) {
        this.authenticator = authenticator;
        this.errorWriter = errorWriter;
        this.meters = meters;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith(ApiPaths.INTERNAL);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        try {
            if (!authenticator.enabled()) {
                TenantContext.set(new TenantPrincipal(ADMIN_SCOPE, "auth-disabled",
                        java.util.EnumSet.allOf(Scope.class), null, Actor.ActorType.SERVICE, true));
                RequestIdFilter.enrichMdc();
                chain.doFilter(request, response);
                return;
            }

            Optional<ApiKeyAuthenticator.ResolvedClient> client =
                    authenticator.authenticate(request.getHeader(HeaderNames.INTERNAL_API_KEY));

            if (client.isEmpty()) {
                reject(response, "missing_or_unknown_api_key", request, ErrorCode.UNAUTHENTICATED);
                return;
            }
            authenticator.checkDeclaredCaller(client.get(), request.getHeader(HeaderNames.INTERNAL_CALLER));
            if (!client.get().scopes().contains(Scope.QUOTA_ADMIN)) {
                // Authenticated but not allowed: 403, not 401.
                reject(response, "insufficient_scope", request, ErrorCode.FORBIDDEN);
                return;
            }

            TenantContext.set(new TenantPrincipal(ADMIN_SCOPE, client.get().definition().id(),
                    client.get().scopes(), null, Actor.ActorType.SERVICE, false));
            // The caller id is the only identity an internal call has; without
            // this it never reaches a log line or the audit actor.
            RequestIdFilter.enrichMdc();
            RequestIdFilter.markInternalCaller(client.get().definition().id());
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private void reject(HttpServletResponse response, String reason, HttpServletRequest request,
                        ErrorCode code) throws IOException {
        meters.counter("storage.auth.rejected", "reason", reason, "surface", "internal").increment();
        log.warn("internal API call rejected ({}) path={} remote={}",
                reason, request.getRequestURI(), request.getRemoteAddr());
        errorWriter.write(request, response, code);
    }
}
