package com.apargo.services.storage.config.properties;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.util.List;
import java.util.Map;

/**
 * {@code media.validation.*}: the single source of upload limits and allowed types.
 *
 * <p>The same for every organisation and project, so changing them needs a restart. What varies per tenant is
 * total capacity: {@code project_storage.max_bytes} in the database, set through the provisioning API.
 */
@Validated
@ConfigurationProperties(prefix = "media.validation")
public record MediaValidationProperties(
        /** Ceiling for any single file. Per-type entries may lower it, never raise it. */
        @DefaultValue("16777216") @Min(1) long maxBytes,
        @DefaultValue("8192") @Min(512) int inspectionHeaderBytes,
        /** Never false in production; enforced by a startup assertion. */
        @DefaultValue("true") boolean rejectOnTypeMismatch,
        /** Optional per-type override. Absent types fall back to {@link #maxBytes()}. */
        Map<String, Long> maxBytesByMediaType,
        Map<String, List<String>> allowedMimeTypesByMediaType) {

    public MediaValidationProperties {
        maxBytesByMediaType = maxBytesByMediaType == null
                ? Map.of() : Map.copyOf(maxBytesByMediaType);
        allowedMimeTypesByMediaType = allowedMimeTypesByMediaType == null
                ? Map.of() : Map.copyOf(allowedMimeTypesByMediaType);
    }

    public long limitFor(String mediaType) {
        return Math.min(maxBytes, maxBytesByMediaType.getOrDefault(mediaType, maxBytes));
    }
}
