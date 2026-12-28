package com.apargo.services.storage.infrastructure.ratelimit;

import com.apargo.services.storage.api.error.ErrorResponseWriter;
import com.apargo.services.storage.api.security.Scope;
import com.apargo.services.storage.api.security.TenantContext;
import com.apargo.services.storage.api.security.TenantPrincipal;
import com.apargo.services.storage.application.port.out.RateLimiterPort;
import com.apargo.services.storage.common.context.RequestContext;
import com.apargo.services.storage.common.context.RequestContextData;
import com.apargo.services.storage.config.properties.RateLimitProperties;
import com.apargo.services.storage.domain.shared.Actor;
import com.apargo.services.storage.domain.shared.TenantRef;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Every tenant arrives through the same few services, so an upload must never count against the service. */
class RateLimitFilterTest {

    private static final Duration MINUTE = Duration.ofMinutes(1);

    private final Map<String, Long> used = new HashMap<>();
    private final RateLimiterPort buckets = (key, tokens, limit) -> {
        long now = used.merge(key, tokens, Long::sum);
        boolean allowed = now <= limit.capacity();
        if (!allowed) {
            used.merge(key, -tokens, Long::sum);
        }
        return new RateLimiterPort.Decision(allowed, limit.capacity(), limit.capacity() - now, MINUTE, false);
    };
    private final RateLimitFilter filter = new RateLimitFilter(buckets,
            new RateLimitProperties(true, true, Map.of(
                    "upload-per-user", new RateLimitProperties.Rule(2, 2, MINUTE),
                    "upload-per-project", new RateLimitProperties.Rule(3, 3, MINUTE)), Map.of()),
            new ErrorResponseWriter(JsonMapper.builder().findAndAddModules().build()), new SimpleMeterRegistry());

    @AfterEach
    void clear() {
        TenantContext.clear();
        RequestContext.clear();
    }

    @Test
    void aBusyTenantDoesNotBlockAnotherOne() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(upload(5, 798, null)).isEqualTo(200);
        }
        assertThat(upload(5, 798, null)).isEqualTo(429);

        assertThat(upload(77, 12, null)).isEqualTo(200);
    }

    @Test
    void aUserOverTheLimitDoesNotBlockTheProject() throws Exception {
        assertThat(upload(5, 798, "940")).isEqualTo(200);
        assertThat(upload(5, 798, "940")).isEqualTo(200);
        assertThat(upload(5, 798, "940")).isEqualTo(429);

        assertThat(upload(5, 798, "941")).as("the refused upload used nothing of the project's").isEqualTo(200);
        assertThat(upload(5, 798, "941")).as("now the project is at its limit").isEqualTo(429);
    }

    private int upload(long orgId, long projectId, String userId) throws Exception {
        TenantContext.set(new TenantPrincipal(new TenantRef(orgId, projectId), "gateway",
                Set.of(Scope.MEDIA_WRITE), null, Actor.ActorType.SERVICE, false));
        RequestContext.set(new RequestContextData("request", userId, "10.0.0.1", Instant.now()));
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(new MockHttpServletRequest("POST", "/api/v1/media/upload"), response, chain);

        assertThat(chain.getRequest() != null).isEqualTo(response.getStatus() == 200);
        return response.getStatus();
    }
}
