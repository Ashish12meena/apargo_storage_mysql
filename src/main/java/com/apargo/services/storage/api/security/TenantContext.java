package com.apargo.services.storage.api.security;

import com.apargo.services.storage.domain.exception.TenantAccessDeniedException;

/**
 * ThreadLocal holder for the principal, valid on the request thread only.
 *
 * <p>Anything asynchronous receives the principal as a parameter: read from a pool thread, a ThreadLocal
 * is empty or holds another request's value.
 */
public final class TenantContext {

    private static final ThreadLocal<TenantPrincipal> HOLDER = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(TenantPrincipal principal) {
        HOLDER.set(principal);
    }

    public static TenantPrincipal getOrNull() {
        return HOLDER.get();
    }

    public static TenantPrincipal require() {
        TenantPrincipal principal = HOLDER.get();
        if (principal == null) {
            throw new TenantAccessDeniedException("no verified principal on this request");
        }
        return principal;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
