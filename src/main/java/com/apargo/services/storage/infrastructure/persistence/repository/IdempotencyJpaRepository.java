package com.apargo.services.storage.infrastructure.persistence.repository;

import com.apargo.services.storage.infrastructure.persistence.entity.IdempotencyRecordEntity;
import com.apargo.services.storage.infrastructure.persistence.entity.IdempotencyRecordId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

interface IdempotencyJpaRepository
        extends JpaRepository<IdempotencyRecordEntity, IdempotencyRecordId> {

    /**
     * 1 when this call created the record, 0 when the key is already there. Not {@code save}: the id is
     * assigned, so JPA would overwrite the existing row instead of failing on it.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            INSERT IGNORE INTO idempotency_record
                   (org_id, project_id, idempotency_key, request_hash, status, created_at, expires_at)
            VALUES (:orgId, :projectId, :key, :hash, 'IN_PROGRESS', :now, :expiresAt)
            """, nativeQuery = true)
    int insertIfAbsent(@Param("orgId") long orgId, @Param("projectId") long projectId,
                       @Param("key") String key, @Param("hash") String hash,
                       @Param("now") Instant now, @Param("expiresAt") Instant expiresAt);

    /** Restarts a record as a new attempt; 0 when another request changed it since {@code seenCreatedAt}. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE IdempotencyRecordEntity r SET r.requestHash = :hash, r.status = 'IN_PROGRESS', "
            + "r.responseStatus = NULL, r.responseBody = NULL, r.createdAt = :now, r.expiresAt = :expiresAt "
            + "WHERE r.orgId = :orgId AND r.projectId = :projectId AND r.idempotencyKey = :key "
            + "AND r.createdAt = :seenCreatedAt")
    int takeOver(@Param("orgId") long orgId, @Param("projectId") long projectId,
                 @Param("key") String key, @Param("hash") String hash,
                 @Param("seenCreatedAt") Instant seenCreatedAt,
                 @Param("now") Instant now, @Param("expiresAt") Instant expiresAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM IdempotencyRecordEntity r WHERE r.expiresAt < :cutoff")
    int deleteExpired(@Param("cutoff") Instant cutoff);
}
