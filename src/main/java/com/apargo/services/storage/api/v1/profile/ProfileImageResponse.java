package com.apargo.services.storage.api.v1.profile;

import io.swagger.v3.oas.annotations.media.Schema;

/** The two values the Auth service stores for the user ({@code PUT /api/v1/auth/profile/avatar}). */
public record ProfileImageResponse(
        @Schema(description = "Id of the image; send it to DELETE to remove the image") String mediaId,
        @Schema(description = "Public link to the image; does not expire") String url) {
}
