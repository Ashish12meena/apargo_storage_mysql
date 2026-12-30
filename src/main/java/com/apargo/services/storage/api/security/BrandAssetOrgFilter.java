package com.apargo.services.storage.api.security;

import com.apargo.services.storage.api.error.ErrorResponseWriter;
import com.apargo.services.storage.common.constants.ApiPaths;
import com.apargo.services.storage.common.constants.HeaderNames;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Whose brand images {@code /api/v1/org/brand-assets} acts on: the organisation in {@code X-Org-Id}. No project
 * is involved. The images are read on {@code /api/v1/brand-assets}, which is public.
 */
public class BrandAssetOrgFilter extends OwnerHeaderFilter {

    /** Request attribute holding the owning organisation's id ({@link Long}). */
    public static final String ORG_ID = "storage.brandAsset.orgId";

    public BrandAssetOrgFilter(ApiKeyAuthenticator authenticator, ErrorResponseWriter errorWriter) {
        super(authenticator, errorWriter, HeaderNames.ORG_ID, ORG_ID);
    }

    /** Upload and delete. */
    public static boolean covers(String path) {
        return isUnder(path, ApiPaths.ORG_BRAND_ASSETS);
    }

    /** Showing an image: public, no organisation header. */
    public static boolean coversPublic(String path) {
        return isUnder(path, ApiPaths.BRAND_ASSETS);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !covers(request.getRequestURI());
    }
}
