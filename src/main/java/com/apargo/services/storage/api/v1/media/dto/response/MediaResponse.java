package com.apargo.services.storage.api.v1.media.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * Wire representation of a media item.
 *
 * <p>{@code storedFilename} carries the media id, not the storage key, which must never leave the service.
 * Kept because existing clients read the field.
 *
 * <p>{@code url} is generated per response, never stored.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MediaResponse(
        String id,
        String originalFilename,
        @Deprecated String storedFilename,
        String contentType,
        String mediaType,
        long fileSizeBytes,
        String status,
        String checksumSha256,
        String url,
        Instant urlExpiresAt,
        Instant uploadedAt,
        String uploadedBy) {
}
