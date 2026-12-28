package com.apargo.services.storage.application.port.in.result;

import java.time.Instant;

/** Read model for a media item. Carries no storage key: a key must never leave the service. */
public record MediaView(
        String id,
        String originalFilename,
        String contentType,
        long sizeBytes,
        String mediaType,
        String status,
        String checksumSha256,
        String downloadUrl,
        Instant downloadUrlExpiresAt,
        Instant createdAt,
        String createdBy) {
}
