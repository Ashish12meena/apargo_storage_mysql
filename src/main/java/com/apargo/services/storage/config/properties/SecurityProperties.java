package com.apargo.services.storage.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * {@code security.*}: one shared API key per calling service, sent in {@code X-Internal-Api-Key}.
 *
 * <p>The key says WHO is calling; the tenant headers say WHICH tenant the call is for. An authenticated
 * caller may name any tenant, which is acceptable only while every caller is a trusted internal service.
 *
 * @param apiKeyEnabled   off by default; the prod profile sets it to true
 * @param clients         one entry per calling service, each with its own key and scopes, so a key can be
 *                        rotated or revoked without touching the others
 */
@Validated
@ConfigurationProperties(prefix = "security")
public record SecurityProperties(
        @DefaultValue("true") boolean apiKeyEnabled,
        List<Client> clients) {

    public SecurityProperties {
        clients = clients == null ? List.of() : List.copyOf(clients);
    }

    /**
     * @param id     caller name, recorded in the audit trail and in logs
     * @param key    the shared secret. NEVER a literal in YAML — always an
     *               environment variable resolved from a secret store.
     * @param scopes what this caller may do: media:read, media:write,
     *               media:delete, media:delete:permanent, quota:read, quota:admin
     * @param fixedOrgId   optional. When set, this caller may ONLY act for this
     *                     organisation and the X-Org-Id header is ignored. Use for
     *                     single-tenant integrations — it removes the
     *                     confused-deputy risk entirely for that caller.
     * @param fixedProjectId optional, same idea at project scope.
     */
    public record Client(String id, String key, List<String> scopes,
                         Long fixedOrgId, Long fixedProjectId) {

        public Client {
            scopes = scopes == null ? List.of() : List.copyOf(scopes);
        }

        public boolean isPinnedToTenant() {
            return fixedOrgId != null;
        }
    }
}