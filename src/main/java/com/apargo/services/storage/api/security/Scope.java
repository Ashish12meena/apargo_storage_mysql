package com.apargo.services.storage.api.security;

import java.util.Arrays;
import java.util.Optional;

/**
 * Permissions of a calling service, configured per API key ({@code security.clients[].scopes}). A scope
 * says what a caller may do, not to whose files: every lookup is tenant-scoped on its own.
 */
public enum Scope {

    MEDIA_READ("media:read"),
    MEDIA_WRITE("media:write"),
    MEDIA_DELETE("media:delete"),
    /** Skips the recovery grace period. Compliance erasure only. */
    MEDIA_DELETE_PERMANENT("media:delete:permanent"),
    QUOTA_READ("quota:read"),
    /** Mutates quota LIMITS. Service credentials only, never end users. */
    QUOTA_ADMIN("quota:admin"),

    /**
     * May ask for an upload to be counted against the quota but never refused by it
     * ({@code X-Quota-Policy: overdraft}).
     *
     * <p>For content the platform is obliged to keep whatever the tenant's plan says:
     * a customer's WhatsApp attachment, which messaging-service stores on receipt. A
     * full quota must not make the platform lose what a customer sent. The bytes are
     * still counted, so usage shows the overrun and the threshold alerts fire.
     * Service credentials only, never end users.
     */
    QUOTA_OVERDRAFT("quota:overdraft"),

    /**
     * Wipes every file for a project or an organisation.
     *
     * <p>Deliberately NOT implied by {@code media:delete}. Deleting a file and
     * deleting a customer's entire library are different blast radii, and the
     * second should require a credential the first does not have.
     */
    TENANT_TEARDOWN("tenant:teardown");

    private final String value;

    Scope(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static Optional<Scope> fromValue(String raw) {
        return Arrays.stream(values()).filter(s -> s.value.equals(raw)).findFirst();
    }
}
