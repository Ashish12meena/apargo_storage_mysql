package com.apargo.services.storage.api.security;

import com.apargo.services.storage.api.error.ErrorResponseWriter;
import com.apargo.services.storage.common.constants.ApiPaths;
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
 * Who is acting on {@code /api/v1/profile-images}: a user, without an organisation or project, so
 * {@link TenantContextFilter} does not apply. Upload and delete need the caller's API key (when the check is
 * on) and {@code X-User-Id}, which the API gateway writes from the checked token after removing any value the
 * client sent. Reading is public.
 */
@Slf4j
public class ProfileImageUserFilter extends OncePerRequestFilter {

    /** Request attribute holding the acting user's id ({@link Long}). */
    public static final String USER_ID = "storage.profileImage.userId";

    private final ApiKeyAuthenticator authenticator;
    private final ErrorResponseWriter errorWriter;

    public ProfileImageUserFilter(ApiKeyAuthenticator authenticator, ErrorResponseWriter errorWriter) {
        this.authenticator = authenticator;
        this.errorWriter = errorWriter;
    }

    /** This path and what is under it, not a longer name that starts the same way. */
    public static boolean covers(String path) {
        return path.equals(ApiPaths.PROFILE_IMAGES) || path.startsWith(ApiPaths.PROFILE_IMAGES + "/");
    }

    public static boolean isRead(HttpServletRequest request) {
        return "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !covers(request.getRequestURI()) || isRead(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (authenticator.enabled()) {
            Optional<ApiKeyAuthenticator.ResolvedClient> client =
                    authenticator.authenticate(request.getHeader(HeaderNames.INTERNAL_API_KEY));
            if (client.isEmpty()) {
                log.warn("rejected profile image request: no API key or an unknown one");
                errorWriter.write(request, response, ErrorCode.UNAUTHENTICATED);
                return;
            }
            Scope needed = "DELETE".equals(request.getMethod()) ? Scope.MEDIA_DELETE : Scope.MEDIA_WRITE;
            if (!client.get().scopes().contains(needed)) {
                errorWriter.write(request, response, ErrorCode.FORBIDDEN);
                return;
            }
        }
        Long userId = userId(request.getHeader(HeaderNames.USER_ID));
        if (userId == null) {
            errorWriter.write(request, response, ErrorCode.BAD_REQUEST,
                    "Missing or invalid header '" + HeaderNames.USER_ID + "'");
            return;
        }
        request.setAttribute(USER_ID, userId);
        chain.doFilter(request, response);
    }

    private static Long userId(String raw) {
        try {
            long id = raw == null ? 0 : Long.parseLong(raw.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
