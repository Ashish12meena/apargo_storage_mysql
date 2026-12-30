package com.apargo.services.storage.domain.brand;

import java.util.Set;

/**
 * The images an organisation can upload for the look of its panel. They count against no quota, so each type
 * has its own small size and short list of formats. A new kind of image is a new line here.
 *
 * <p>SVG is left out on purpose: it can contain scripts, and the links are public.
 */
public enum BrandAssetType {

    LOGO(1024 * 1024, "jpg", "png", "webp"),
    LOGO_DARK(1024 * 1024, "jpg", "png", "webp"),
    FAVICON(200 * 1024, "ico", "png");

    private final long maxBytes;
    private final Set<String> extensions;

    BrandAssetType(long maxBytes, String... extensions) {
        this.maxBytes = maxBytes;
        this.extensions = Set.of(extensions);
    }

    public long maxBytes() {
        return maxBytes;
    }

    public boolean accepts(String extension) {
        return extensions.contains(extension);
    }
}
