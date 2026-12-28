package com.apargo.services.storage.api.security;

import com.apargo.services.storage.domain.shared.Actor;
import com.apargo.services.storage.domain.shared.TenantRef;

import java.util.Set;

/**
 * Caller identity, the only source of a {@link TenantRef} on a request. Built only by
 * {@link ApiKeyAuthenticator}, after the API key check when that is on.
 */
public record TenantPrincipal(
        TenantRef tenant,
        String userId,
        Set<Scope> scopes,
        /** Always null with API keys. */
        String tokenId,
        Actor.ActorType actorType,
        /** True when identity came from legacy headers during the migration window. */
        boolean legacy) {

    public TenantPrincipal {
        scopes = scopes == null ? Set.of() : Set.copyOf(scopes);
    }

    public boolean hasScope(Scope scope) {
        return scopes.contains(scope);
    }

    public Actor asActor(String requestIp) {
        return new Actor(userId, actorType, requestIp);
    }

    public long orgId() {
        return tenant.orgId();
    }

    public long projectId() {
        return tenant.projectId();
    }
}
