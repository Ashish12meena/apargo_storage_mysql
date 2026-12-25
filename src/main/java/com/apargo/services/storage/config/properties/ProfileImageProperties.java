package com.apargo.services.storage.config.properties;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * {@code profile-image.*}
 *
 * @param secret   signs the owner into the image id. Changing it keeps existing images visible, but their
 *                 owners can no longer delete them
 * @param baseUrl  public address of the API gateway, the start of every image link
 * @param maxBytes largest accepted image
 */
@Validated
@ConfigurationProperties(prefix = "profile-image")
public record ProfileImageProperties(String secret, String baseUrl,
                                     @DefaultValue("2097152") @Min(1) long maxBytes) {

    private static final int MIN_SECRET_LENGTH = 32;

    public ProfileImageProperties {
        secret = secret == null ? "" : secret.trim();
        baseUrl = baseUrl == null ? "" : baseUrl.trim().replaceAll("/+$", "");
        if (!secret.isEmpty() && secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalArgumentException(
                    "profile-image.secret must be at least " + MIN_SECRET_LENGTH + " characters");
        }
    }

    /** Both values are needed; without them uploads and deletes answer 503 and the rest of storage works. */
    public boolean configured() {
        return !secret.isEmpty() && !baseUrl.isEmpty();
    }
}
