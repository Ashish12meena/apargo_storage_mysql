package com.apargo.services.storage.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.apargo.services.storage.config.properties.SecurityProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/**
 * The API gateway's client as application.yml declares it: every browser call reaches storage as this caller once
 * {@code INTERNAL_API_AUTH_ENABLED} is on, so it must authenticate, carry only what a user may do, and fail the
 * start-up when its key is missing (gateway memory D57).
 */
class GatewayClientTest {

    private static final String GATEWAY_KEY = "gateway-test-key-0123456789abcdefghijkl";

    private static SecurityProperties bind(Map<String, Object> env) throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("env", env));
        for (PropertySource<?> source : new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"))) {
            environment.getPropertySources().addLast(source);
        }
        return Binder.get(environment).bind("security", SecurityProperties.class).get();
    }

    private static Map<String, Object> allKeys() {
        return Map.of(
                "INTERNAL_API_AUTH_ENABLED", "true",
                "INTERNAL_API_KEY_GATEWAY", GATEWAY_KEY,
                "INTERNAL_API_KEY_CONTACT", "contact-test-key-0123456789abcdefghijkl",
                "INTERNAL_API_KEY_MESSAGING", "messaging-test-key-0123456789abcdefghij");
    }

    @Test
    void theGatewayKeyAuthenticatesWithUserLevelScopesOnly() throws IOException {
        ApiKeyAuthenticator authenticator = new ApiKeyAuthenticator(bind(allKeys()), new SimpleMeterRegistry());

        ApiKeyAuthenticator.ResolvedClient client = authenticator.authenticate(GATEWAY_KEY).orElseThrow();
        TenantPrincipal principal = authenticator.toPrincipal(client, 5L, 12L).orElseThrow();

        assertThat(client.definition().id()).isEqualTo("gateway");
        assertThat(principal.scopes()).containsExactlyInAnyOrder(
                Scope.MEDIA_READ, Scope.MEDIA_WRITE, Scope.MEDIA_DELETE, Scope.QUOTA_READ);
        // A browser user may never erase for good, overdraw the quota or change quota limits.
        assertThat(principal.scopes()).doesNotContain(
                Scope.MEDIA_DELETE_PERMANENT, Scope.QUOTA_OVERDRAFT, Scope.QUOTA_ADMIN, Scope.TENANT_TEARDOWN);
        assertThat(principal.orgId()).isEqualTo(5L);
        assertThat(principal.projectId()).isEqualTo(12L);
    }

    @Test
    void theGatewayStillNeedsBothTenantHeaders() throws IOException {
        ApiKeyAuthenticator authenticator = new ApiKeyAuthenticator(bind(allKeys()), new SimpleMeterRegistry());
        ApiKeyAuthenticator.ResolvedClient client = authenticator.authenticate(GATEWAY_KEY).orElseThrow();

        assertThat(authenticator.toPrincipal(client, 5L, null)).isEmpty();
    }

    @Test
    void withTheCheckOnAMissingGatewayKeyStopsTheStart() throws IOException {
        Map<String, Object> env = new java.util.HashMap<>(allKeys());
        env.remove("INTERNAL_API_KEY_GATEWAY");
        SecurityProperties properties = bind(env);

        assertThatIllegalStateException()
                .isThrownBy(() -> new ApiKeyAuthenticator(properties, new SimpleMeterRegistry()))
                .withMessageContaining("security.clients[gateway].key is not set");
    }

    @Test
    void withTheCheckOffAMissingGatewayKeyIsSkipped() throws IOException {
        ApiKeyAuthenticator authenticator = new ApiKeyAuthenticator(bind(Map.of()), new SimpleMeterRegistry());

        assertThat(authenticator.authenticate(GATEWAY_KEY)).isEmpty();
    }
}
