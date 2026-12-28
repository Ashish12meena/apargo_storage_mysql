package com.apargo.services.storage.infrastructure.persistence.repository;

import com.apargo.services.storage.application.port.out.IdempotencyPort;
import com.apargo.services.storage.domain.exception.IdempotencyConflictException;
import com.apargo.services.storage.domain.shared.TenantRef;
import com.apargo.services.storage.infrastructure.persistence.entity.IdempotencyRecordEntity;
import com.apargo.services.storage.infrastructure.persistence.entity.IdempotencyRecordId;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Implements {@link IdempotencyPort}. The primary key decides which of several simultaneous requests runs.
 *
 * <p>{@code REQUIRES_NEW}: the record must be visible to other requests while the upload runs.
 */
@Repository
public class IdempotencyAdapter implements IdempotencyPort {

    private static final Duration RETENTION = Duration.ofHours(24);

    /** Longer than any upload may take. An older attempt was cut off by a stop, and its key is free again. */
    private static final Duration ABANDONED_AFTER = Duration.ofMinutes(5);

    private final IdempotencyJpaRepository jpa;

    public IdempotencyAdapter(IdempotencyJpaRepository jpa) {
        this.jpa = jpa;
    }

    /** Read committed, so that the second look sees a record another request has just written. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    public Optional<StoredResponse> beginOrReplay(TenantRef tenant, String key, String requestHash) {
        Instant now = Instant.now();
        IdempotencyRecordId id = new IdempotencyRecordId(tenant.orgId(), tenant.projectId(), key);

        Optional<IdempotencyRecordEntity> found = jpa.findById(id);
        if (found.isEmpty()) {
            if (jpa.insertIfAbsent(tenant.orgId(), tenant.projectId(), key, requestHash,
                    now, now.plus(RETENTION)) == 1) {
                return Optional.empty();
            }
            found = jpa.findById(id);
            if (found.isEmpty()) {
                // The other request failed and removed its record in this moment; the caller may retry.
                return Optional.of(inProgress());
            }
        }

        IdempotencyRecordEntity row = found.get();
        boolean inProgress = StoredResponse.Status.IN_PROGRESS.name().equals(row.getStatus());
        if (row.getExpiresAt().isBefore(now)
                || (inProgress && row.getCreatedAt().isBefore(now.minus(ABANDONED_AFTER)))) {
            boolean ours = jpa.takeOver(tenant.orgId(), tenant.projectId(), key, requestHash,
                    row.getCreatedAt(), now, now.plus(RETENTION)) == 1;
            return ours ? Optional.empty() : Optional.of(inProgress());
        }
        if (!row.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException("key reused with a different payload");
        }
        return Optional.of(new StoredResponse(
                StoredResponse.Status.valueOf(row.getStatus()),
                row.getResponseStatus() == null ? 0 : row.getResponseStatus(),
                row.getResponseBody()));
    }

    private static StoredResponse inProgress() {
        return new StoredResponse(StoredResponse.Status.IN_PROGRESS, 0, null);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void complete(TenantRef tenant, String key, int httpStatus, String responseJson) {
        jpa.findById(new IdempotencyRecordId(tenant.orgId(), tenant.projectId(), key))
                .ifPresent(row -> {
                    row.setStatus(StoredResponse.Status.COMPLETED.name());
                    row.setResponseStatus(httpStatus);
                    row.setResponseBody(responseJson);
                    jpa.save(row);
                });
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(TenantRef tenant, String key, String reason) {
        // Deleted rather than marked FAILED: a failed attempt must not block a
        // legitimate retry with the same key.
        IdempotencyRecordId id = new IdempotencyRecordId(tenant.orgId(), tenant.projectId(), key);
        jpa.findById(id)
                .filter(row -> StoredResponse.Status.IN_PROGRESS.name().equals(row.getStatus()))
                .ifPresent(jpa::delete);
    }

    @Override
    @Transactional
    public int deleteExpiredBefore(Instant cutoff) {
        return jpa.deleteExpired(cutoff);
    }
}
