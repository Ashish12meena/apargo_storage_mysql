package com.apargo.services.storage.api.internal.quota.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** @param projectId null for org-scope provisioning */
public record ProvisionQuotaRequest(
        @NotNull @Min(1) Long orgId,
        @Min(1) Long projectId,
        @NotNull @Min(0) Long maxBytes) {
}
