package com.apargo.services.storage.api.security;

import com.apargo.services.storage.api.error.ErrorResponseWriter;
import com.apargo.services.storage.common.constants.HeaderNames;
import com.apargo.services.storage.common.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * For files owned by one user or one organisation instead of a project, so {@link TenantContextFilter} does not
 * apply. A write needs the caller's API key (when the check is on) and the owner's id header, which the API
 * gateway writes from the checked token after removing any value the client sent.
 */
@Slf4j
abstract class OwnerHeaderFilter extends OncePerRequestFilter {

    private final ApiKeyAuthenticator authenticator;
    private final ErrorResponseWriter errorWriter;
    private final String ownerHeader;
    private final String ownerAttribute;

    /** @param ownerAttribute request attribute that receives the owner's id ({@link Long}) */
    OwnerHeaderFilter(ApiKeyAuthenticator authenticator, ErrorResponseWriter errorWriter,
                      String ownerHeader, String ownerAttribute) {
        this.authenticator = authenticator;
        this.errorWriter = errorWriter;
        this.ownerHeader = ownerHeader;
        this.ownerAttribute = ownerAttribute;
    }

    /** This path and what is under it, not a longer name that starts the same way. */
    static boolean isUnder(String path, String base) {
        return path.equals(base) || path.startsWith(base + "/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (authenticator.enabled()) {
            Optional<ApiKeyAuthenticator.ResolvedClient> client =
                    authenticator.authenticate(request.getHeader(HeaderNames.INTERNAL_API_KEY));
            if (client.isEmpty()) {
                log.warn("rejected request to {}: no API key or an unknown one", request.getRequestURI());
                errorWriter.write(request, response, ErrorCode.UNAUTHENTICATED);
                return;
            }
            Scope needed = "DELETE".equals(request.getMethod()) ? Scope.MEDIA_DELETE : Scope.MEDIA_WRITE;
            if (!client.get().scopes().contains(needed)) {
                errorWriter.write(request, response, ErrorCode.FORBIDDEN);
                return;
            }
        }
        Long ownerId = ownerId(request);
        if (ownerId == null) {
            errorWriter.write(request, response, ErrorCode.BAD_REQUEST,
                    "Missing or invalid header '" + ownerHeader + "'");
            return;
        }
        request.setAttribute(ownerAttribute, ownerId);
        chain.doFilter(request, response);
    }

    /** The owner's id; null = missing or invalid, answered with 400. */
    protected Long ownerId(HttpServletRequest request) {
        return positiveId(request.getHeader(ownerHeader));
    }

    private static Long positiveId(String raw) {
        try {
            long id = raw == null ? 0 : Long.parseLong(raw.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
