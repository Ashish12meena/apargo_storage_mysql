package com.apargo.services.storage.application.port.out;

import com.apargo.services.storage.domain.quota.Quota;
import com.apargo.services.storage.domain.quota.QuotaReservation;
import com.apargo.services.storage.domain.shared.ByteSize;
import com.apargo.services.storage.domain.shared.TenantRef;

import java.util.Optional;

/**
 * Quota persistence and quota arithmetic.
 *
 * <p>Reservation is one operation rather than read-modify-write in a service: a single conditional UPDATE
 * lets the database keep usage within the limit, with no row lock held and no retry loop.
 */
public interface QuotaRepositoryPort {

    /** Atomic and all-or-nothing across both scopes. Locks PROJECT then ORG. */
    QuotaReservation reserve(TenantRef tenant, ByteSize amount);

    /**
     * Adds {@code amount} to both scopes' usage with no limit check: the overdraft policy, which
     * counts and never refuses. Usage may end above the limit. A scope with no quota row is left
     * alone. Locks PROJECT then ORG, like {@link #reserve}.
     */
    void reserveOverdraft(TenantRef tenant, ByteSize amount);

    /** Idempotent-safe release. Floors at zero rather than going negative. */
    void release(TenantRef tenant, ByteSize amount);

    Optional<Quota> findOrgQuota(long orgId);

    Optional<Quota> findProjectQuota(TenantRef tenant);

    Quota upsertOrgQuota(long orgId, ByteSize max);

    Quota upsertProjectQuota(TenantRef tenant, ByteSize max);

    /** Reconciliation: overwrite consumption with a recomputed truth. */
    long correctUsage(TenantRef tenant, ByteSize actual);

    /** Largest project limit in an org. Guards a downward org-limit change. */
    long maxProjectLimit(long orgId);

    /** Sum of project limits excluding one project. Used only when overcommit is off. */
    long sumProjectLimitsExcluding(TenantRef tenant);
}
