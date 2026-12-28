package com.apargo.services.storage.application.service;

import com.apargo.services.storage.application.port.out.IdempotencyPort;
import com.apargo.services.storage.common.util.Sha256;
import com.apargo.services.storage.domain.exception.RequestInProgressException;
import com.apargo.services.storage.domain.shared.ByteSize;
import com.apargo.services.storage.domain.shared.TenantRef;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;

/**
 * Wraps an upload in an idempotency record, so a retry with the same key is answered from the first one.
 *
 * <p>The stored response is the media id, not a serialised body: a replay re-reads the row, so it can never
 * drift from the record it describes.
 */
@Component
@Slf4j
public class IdempotencyGuard {

    private final IdempotencyPort idempotency;

    public IdempotencyGuard(IdempotencyPort idempotency) {
        this.idempotency = idempotency;
    }

    /**
     * @param key    client-supplied {@code X-Idempotency-Key}; when null the
     *               operation runs unguarded
     * @param replay resolves a previously-stored media id back to a result
     * @param action the operation itself, returning the media id and the result
     */
    public <T> T execute(TenantRef tenant, String key, String requestHash,
                         Function<String, Optional<T>> replay,
                         Supplier<Recorded<T>> action) {

        if (key == null || key.isBlank()) {
            return action.get().result();
        }

        // Throws IdempotencyConflictException (409 IDEMPOTENCY_KEY_REUSED) when the same key arrives with
        // a different payload — silently replaying the wrong response would be worse.
        Optional<IdempotencyPort.StoredResponse> existing =
                idempotency.beginOrReplay(tenant, key, requestHash);

        if (existing.isPresent()) {
            IdempotencyPort.StoredResponse stored = existing.get();
            if (stored.status() == IdempotencyPort.StoredResponse.Status.IN_PROGRESS) {
                throw new RequestInProgressException("idempotency key " + key + " is in flight");
            }
            Optional<T> replayed = replay.apply(stored.responseJson());
            if (replayed.isPresent()) {
                log.info("replayed idempotent request for key {}", key);
                return replayed.get();
            }
            // The record survived but its file is gone — treat as a fresh
            // attempt rather than failing a legitimate retry.
            log.warn("idempotency record for key {} has no resolvable result; re-running", key);
        }

        Recorded<T> recorded;
        try {
            recorded = action.get();
        } catch (RuntimeException e) {
            releaseKey(tenant, key, e);
            throw e;
        }
        try {
            idempotency.complete(tenant, key, 201, recorded.mediaId());
        } catch (RuntimeException e) {
            // The file is stored: an error now would make the caller upload it a second time.
            log.error("could not record the result for idempotency key {}; a retry would store the file again",
                    key, e);
        }
        return recorded.result();
    }

    /** A failed attempt must not block a legitimate retry with the same key. */
    private void releaseKey(TenantRef tenant, String key, RuntimeException cause) {
        try {
            idempotency.fail(tenant, key, cause.toString());
        } catch (RuntimeException e) {
            cause.addSuppressed(e);
        }
    }

    /** Canonical request fingerprint. Any material change produces a new hash. */
    public String hashUpload(TenantRef tenant, String filename, String contentType, ByteSize size) {
        return Sha256.ofUtf8(tenant.orgId() + "|" + tenant.projectId() + "|"
                + filename + "|" + contentType + "|" + size.value());
    }

    /** The outcome of a guarded action: what to store, and what to return. */
    public record Recorded<T>(String mediaId, T result) {
    }
}
