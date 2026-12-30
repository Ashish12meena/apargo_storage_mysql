package com.apargo.services.storage.application.service;

import com.apargo.services.storage.application.port.out.ContentInspectorPort;
import com.apargo.services.storage.application.port.out.StoragePort;
import com.apargo.services.storage.config.properties.BrandAssetProperties;
import com.apargo.services.storage.domain.brand.BrandAssetId;
import com.apargo.services.storage.domain.brand.BrandAssetType;
import com.apargo.services.storage.domain.exception.ContentTypeNotAllowedException;
import com.apargo.services.storage.domain.exception.InvalidMediaException;
import com.apargo.services.storage.domain.exception.MediaNotFoundException;
import com.apargo.services.storage.domain.exception.MediaTooLargeException;
import com.apargo.services.storage.domain.exception.ServiceBusyException;
import com.apargo.services.storage.domain.media.MediaType;
import com.apargo.services.storage.domain.shared.ByteSize;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Arrays;

/**
 * An organisation's logo, favicon and other images for the look of its panel. They have no {@code media} row,
 * count against no quota and never appear in a media library. Which image is in use is kept by the Organization
 * service ({@code organization_branding}); this service only keeps the file.
 */
@Service
@Slf4j
public class BrandAssetService {

    private static final int HEADER_BYTES = 8192;
    /** Object metadata only: no project owns a brand image. */
    private static final long NO_PROJECT = 0L;

    private final StoragePort storage;
    private final ContentInspectorPort inspector;
    private final BrandAssetSigner signer;
    private final BrandAssetProperties properties;

    public BrandAssetService(StoragePort storage, ContentInspectorPort inspector, BrandAssetSigner signer,
                             BrandAssetProperties properties) {
        this.storage = storage;
        this.inspector = inspector;
        this.signer = signer;
        this.properties = properties;
        if (!properties.configured()) {
            log.warn("brand-asset.secret or brand-asset.base-url is not set: brand image upload and delete answer 503");
        }
    }

    /** Before the file is read into memory. */
    public void checkSize(BrandAssetType type, long bytes) {
        if (bytes <= 0) {
            throw new InvalidMediaException("brand image is empty");
        }
        if (bytes > type.maxBytes()) {
            throw new MediaTooLargeException(type + " of " + bytes + " bytes, limit " + type.maxBytes());
        }
    }

    public BrandAssetId upload(long orgId, BrandAssetType type, byte[] content) {
        requireConfigured();
        checkSize(type, content.length);
        // Judged by its bytes alone: neither the client's Content-Type nor the file name is a proof.
        String detected = inspector.inspect(Arrays.copyOf(content, Math.min(content.length, HEADER_BYTES)), null, null)
                .detected();
        String extension = BrandAssetId.extensionFor(detected)
                .filter(type::accepts)
                .orElseThrow(() -> new ContentTypeNotAllowedException(type + " detected as " + detected));

        BrandAssetId id = signer.issue(orgId, extension);
        storage.put(new ByteArrayInputStream(content), new StoragePort.PutRequest(id.storageKey(),
                ByteSize.of(content.length), detected, MediaType.IMAGE, orgId, NO_PROJECT));
        log.info("brand image stored: org={} type={} contentType={} bytes={}", orgId, type, detected, content.length);
        return id;
    }

    public BrandAsset open(String rawId) {
        BrandAssetId id = parse(rawId);
        long size = storage.head(id.storageKey())
                .orElseThrow(() -> new MediaNotFoundException("no such brand image"))
                .size().value();
        return new BrandAsset(id, size, storage.read(id.storageKey()));
    }

    /** Deleting twice is a success. Another organisation's image is a 404, the same as one that never existed. */
    public void delete(long orgId, String rawId) {
        requireConfigured();
        BrandAssetId id = parse(rawId);
        if (!signer.isOwner(id, orgId)) {
            throw new MediaNotFoundException("brand image does not belong to organisation " + orgId);
        }
        storage.delete(id.storageKey());
        log.info("brand image deleted: org={}", orgId);
    }

    private BrandAssetId parse(String rawId) {
        return BrandAssetId.parse(rawId)
                .orElseThrow(() -> new MediaNotFoundException("not a brand image id"));
    }

    private void requireConfigured() {
        if (!properties.configured()) {
            throw new ServiceBusyException("brand-asset.secret / brand-asset.base-url not set");
        }
    }

    /** An image ready to stream; the caller closes {@code content}. */
    public record BrandAsset(BrandAssetId id, long size, InputStream content) {
    }
}
