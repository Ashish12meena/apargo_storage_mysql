package com.apargo.services.storage.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code brand-asset.*}. Sizes and formats are per type, in {@code BrandAssetType}.
 *
 * @param secret  signs the owning organisation into the image id. Changing it keeps existing images visible, but
 *                they can no longer be deleted
 * @param baseUrl public address of the API gateway, the start of every image link
 */
@ConfigurationProperties(prefix = "brand-asset")
public record BrandAssetProperties(String secret, String baseUrl) {

    private static final int MIN_SECRET_LENGTH = 32;

    public BrandAssetProperties {
        secret = secret == null ? "" : secret.trim();
        baseUrl = baseUrl == null ? "" : baseUrl.trim().replaceAll("/+$", "");
        if (!secret.isEmpty() && secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalArgumentException(
                    "brand-asset.secret must be at least " + MIN_SECRET_LENGTH + " characters");
        }
    }

    /** Both values are needed; without them uploads and deletes answer 503 and the rest of storage works. */
    public boolean configured() {
        return !secret.isEmpty() && !baseUrl.isEmpty();
    }
}
