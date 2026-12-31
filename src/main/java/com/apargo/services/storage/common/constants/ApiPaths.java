package com.apargo.services.storage.common.constants;

/**
 * Every route this service exposes.
 *
 * <p>{@link #MEDIA_SERVE} is FROZEN: absolute URLs built from it are persisted in
 * another service's database, so the path may never move. Behaviour may change;
 * the URL may not.
 */
public final class ApiPaths {

    private ApiPaths() {
    }

    public static final String API_V1 = "/api/v1";
    public static final String MEDIA = API_V1 + "/media";
    public static final String QUOTA = API_V1 + "/quota";

    /** Users' profile pictures: user scope, no organisation or project. Links to it are stored by Auth. */
    public static final String PROFILE_IMAGES = API_V1 + "/profile-images";

    /** Upload and delete of an organisation's brand images (logo, favicon): organisation scope, no project. */
    public static final String ORG_BRAND_ASSETS = API_V1 + "/org/brand-assets";

    /** The same for the platform's own look: system scope, no organisation header. */
    public static final String SYSTEM_BRAND_ASSETS = API_V1 + "/system/brand-assets";

    /** Showing a brand image, public. Links to it are stored by the Organization service, so it may not move. */
    public static final String BRAND_ASSETS = API_V1 + "/brand-assets";

    /** FROZEN — persisted downstream. */
    public static final String MEDIA_SERVE = MEDIA + "/serve";

    /**
     * Batch upload. The multipart field name is {@code files}, hardcoded by
     * {@code template-service}; this path must stay a prefix-match sibling of
     * {@code /media/upload} so the rate limiter can single it out.
     */
    public static final String MEDIA_UPLOAD_BATCH = MEDIA + "/upload/batch";

    /** Direct-upload sessions; {@code Location} of a created session. */
    public static final String MEDIA_UPLOADS = MEDIA + "/uploads";

    /** {@code Location} value for a media item: a path, so no internal host leaks through a gateway. */
    public static String mediaLocation(String mediaId) {
        return MEDIA + "/" + mediaId;
    }

    /** {@code Location} value for a direct-upload session. */
    public static String uploadSessionLocation(String uploadId) {
        return MEDIA_UPLOADS + "/" + uploadId;
    }

    /** Servlet error path, answered in the standard wrapper by {@code ApiErrorController}. */
    public static final String ERROR = "/error";

    public static final String INTERNAL = "/internal";
    public static final String INTERNAL_QUOTA = INTERNAL + "/quota";
    public static final String INTERNAL_MEDIA = INTERNAL + "/media";
}
