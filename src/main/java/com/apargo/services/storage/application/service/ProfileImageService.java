package com.apargo.services.storage.application.service;

import com.apargo.services.storage.application.port.out.ContentInspectorPort;
import com.apargo.services.storage.application.port.out.StoragePort;
import com.apargo.services.storage.config.properties.ProfileImageProperties;
import com.apargo.services.storage.domain.exception.ContentTypeNotAllowedException;
import com.apargo.services.storage.domain.exception.InvalidMediaException;
import com.apargo.services.storage.domain.exception.MediaNotFoundException;
import com.apargo.services.storage.domain.exception.MediaTooLargeException;
import com.apargo.services.storage.domain.exception.ServiceBusyException;
import com.apargo.services.storage.domain.media.MediaType;
import com.apargo.services.storage.domain.profile.ProfileImageId;
import com.apargo.services.storage.domain.shared.ByteSize;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Users' profile pictures. They belong to a user, not to an organisation or project, so they have no
 * {@code media} row, count against no quota and never appear in a media library. Which picture a user has is
 * kept by the Auth service ({@code avatar_media_id}, {@code avatar_url}); this service only keeps the file.
 */
@Service
@Slf4j
public class ProfileImageService {

    private static final int HEADER_BYTES = 8192;
    /** Object metadata only: no organisation or project owns a profile image. */
    private static final long NO_TENANT = 0L;

    private final StoragePort storage;
    private final ContentInspectorPort inspector;
    private final ProfileImageSigner signer;
    private final ProfileImageProperties properties;

    public ProfileImageService(StoragePort storage, ContentInspectorPort inspector, ProfileImageSigner signer,
                               ProfileImageProperties properties) {
        this.storage = storage;
        this.inspector = inspector;
        this.signer = signer;
        this.properties = properties;
        if (!properties.configured()) {
            log.warn("profile-image.secret or profile-image.base-url is not set: profile image upload and "
                    + "delete answer 503");
        }
    }

    /** Before the file is read into memory. */
    public void checkSize(long bytes) {
        if (bytes <= 0) {
            throw new InvalidMediaException("profile image is empty");
        }
        if (bytes > properties.maxBytes()) {
            throw new MediaTooLargeException("profile image of " + bytes + " bytes, limit " + properties.maxBytes());
        }
    }

    public ProfileImageId upload(long userId, byte[] content) {
        requireConfigured();
        checkSize(content.length);
        // Judged by its bytes alone: neither the client's Content-Type nor the file name is a proof.
        String type = inspector.inspect(Arrays.copyOf(content, Math.min(content.length, HEADER_BYTES)), null, null)
                .detected();
        String extension = ProfileImageId.extensionFor(type)
                .orElseThrow(() -> new ContentTypeNotAllowedException("profile image detected as " + type));

        ProfileImageId id = signer.issue(userId, extension);
        storage.put(new ByteArrayInputStream(content), new StoragePort.PutRequest(id.storageKey(),
                ByteSize.of(content.length), type, MediaType.IMAGE, NO_TENANT, NO_TENANT));
        log.info("profile image stored: user={} type={} bytes={}", userId, type, content.length);
        return id;
    }

    public ProfileImage open(String rawId) {
        ProfileImageId id = parse(rawId);
        long size = storage.head(id.storageKey())
                .orElseThrow(() -> new MediaNotFoundException("no such profile image"))
                .size().value();
        return new ProfileImage(id, size, storage.read(id.storageKey()));
    }

    /** Deleting twice is a success. Another user's image is a 404, the same as one that never existed. */
    public void delete(long userId, String rawId) {
        requireConfigured();
        ProfileImageId id = parse(rawId);
        if (!signer.isOwner(id, userId)) {
            throw new MediaNotFoundException("profile image does not belong to user " + userId);
        }
        storage.delete(id.storageKey());
        log.info("profile image deleted: user={}", userId);
    }

    private ProfileImageId parse(String rawId) {
        return ProfileImageId.parse(rawId)
                .orElseThrow(() -> new MediaNotFoundException("not a profile image id"));
    }

    private void requireConfigured() {
        if (!properties.configured()) {
            throw new ServiceBusyException("profile-image.secret / profile-image.base-url not set");
        }
    }

    /** An image ready to stream; the caller closes {@code content}. */
    public record ProfileImage(ProfileImageId id, long size, InputStream content) {
    }
}
