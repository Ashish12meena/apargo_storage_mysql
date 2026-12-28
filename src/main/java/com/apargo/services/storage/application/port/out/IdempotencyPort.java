package com.apargo.services.storage.application.port.out;

import com.apargo.services.storage.domain.shared.TenantRef;

import java.time.Instant;
import java.util.Optional;

/**
 * Retry safety for uploads: a retry after a timeout must not create a second file, row and quota charge.
 *
 * <p>Records are tenant-scoped so keys cannot collide or be probed across orgs. The request hash is stored
 * so that reusing a key for a DIFFERENT request is rejected.
 */
public interface IdempotencyPort {

    /**
     * @return empty when this is the first attempt (a reservation is recorded);
     *         present when a prior attempt exists and should be replayed
     */
    Optional<StoredResponse> beginOrReplay(TenantRef tenant, String key, String requestHash);

    void complete(TenantRef tenant, String key, int httpStatus, String responseJson);

    void fail(TenantRef tenant, String key, String reason);

    int deleteExpiredBefore(Instant cutoff);

    record StoredResponse(Status status, int httpStatus, String responseJson) {

        public enum Status {
            IN_PROGRESS,
            COMPLETED,
            FAILED
        }
    }
}
