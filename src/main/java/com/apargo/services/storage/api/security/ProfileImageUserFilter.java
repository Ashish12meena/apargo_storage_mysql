package com.apargo.services.storage.api.security;

import com.apargo.services.storage.api.error.ErrorResponseWriter;
import com.apargo.services.storage.common.constants.ApiPaths;
import com.apargo.services.storage.common.constants.HeaderNames;
import jakarta.servlet.http.HttpServletRequest;

/** Who is acting on {@code /api/v1/profile-images}: the user in {@code X-User-Id}. Reading is public. */
public class ProfileImageUserFilter extends OwnerHeaderFilter {

    /** Request attribute holding the acting user's id ({@link Long}). */
    public static final String USER_ID = "storage.profileImage.userId";

    public ProfileImageUserFilter(ApiKeyAuthenticator authenticator, ErrorResponseWriter errorWriter) {
        super(authenticator, errorWriter, HeaderNames.USER_ID, USER_ID);
    }

    public static boolean covers(String path) {
        return isUnder(path, ApiPaths.PROFILE_IMAGES);
    }

    public static boolean isRead(HttpServletRequest request) {
        return "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !covers(request.getRequestURI()) || isRead(request);
    }
}
