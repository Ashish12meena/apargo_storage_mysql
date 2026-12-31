package com.apargo.services.storage.application.service;

import com.apargo.services.storage.config.properties.BrandAssetProperties;
import com.apargo.services.storage.domain.brand.BrandAssetId;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Issues brand image ids and checks their owner, an organisation or the platform. */
@Component
public class BrandAssetSigner {

    /** Owner of the platform's own images. No organisation has this id, and {@code X-Org-Id: 0} is refused. */
    public static final long PLATFORM = 0L;

    private static final String KIND = "brand-asset";

    private final BrandAssetProperties properties;

    public BrandAssetSigner(BrandAssetProperties properties) {
        this.properties = properties;
    }

    public BrandAssetId issue(long orgId, String extension) {
        String random = UUID.randomUUID().toString().replace("-", "");
        return new BrandAssetId(random, sign(random, orgId), extension);
    }

    public boolean isOwner(BrandAssetId id, long orgId) {
        return OwnerSignature.same(sign(id.random(), orgId), id.signature());
    }

    private String sign(String random, long orgId) {
        return OwnerSignature.of(properties.secret(), KIND, random, orgId);
    }
}
