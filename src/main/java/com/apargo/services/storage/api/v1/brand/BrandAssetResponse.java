package com.apargo.services.storage.api.v1.brand;

import io.swagger.v3.oas.annotations.media.Schema;

/** The uploaded image. The Organization service stores {@code url} ({@code PUT /api/v1/organizations/branding}). */
public record BrandAssetResponse(
        @Schema(description = "Id of the image, also the last part of url; send it to DELETE to remove the image")
        String mediaId,
        @Schema(description = "Public link to the image; does not expire") String url) {
}
