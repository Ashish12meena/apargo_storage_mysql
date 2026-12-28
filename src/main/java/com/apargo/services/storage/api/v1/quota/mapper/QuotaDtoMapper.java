package com.apargo.services.storage.api.v1.quota.mapper;

import com.apargo.services.storage.api.v1.quota.dto.response.QuotaResponse;
import com.apargo.services.storage.application.port.in.result.QuotaView;
import org.springframework.stereotype.Component;

/**
 * Quota domain view to wire shape, shared by {@code /api/v1/quota} and {@code /internal/quota} so the two
 * cannot drift apart.
 */
@Component
public class QuotaDtoMapper {

    public QuotaResponse toResponse(QuotaView view) {
        return new QuotaResponse(view.orgId(), view.projectId(), view.maxBytes(),
                view.usedBytes(), view.remainingBytes(), view.utilisation());
    }
}
