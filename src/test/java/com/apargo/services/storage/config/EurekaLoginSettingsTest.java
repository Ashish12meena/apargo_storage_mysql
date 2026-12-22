package com.apargo.services.storage.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.cloud.netflix.eureka.EurekaClientConfigBean;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * eureka-server asks for a login. platform.env holds the Eureka address with placeholders for the login,
 * and this service's own .env holds the password, so platform.env carries no secret (doc 106, section F).
 * Binds this service's application.yml the way the Eureka client does, without connecting to a server.
 */
class EurekaLoginSettingsTest {

    /** The line in ../platform.env. */
    private static final String PLATFORM_EUREKA_ZONE =
            "http://${EUREKA_USERNAME:eureka}:${EUREKA_PASSWORD:}@146.88.24.123:8761/eureka/";

    @Test
    void thePasswordFromThisServicesEnvGoesIntoTheEurekaUrl() throws IOException {
        assertThat(eurekaUrl(Map.of("EUREKA_PASSWORD", "Ab9.x_y~z-0123456789")))
                .isEqualTo("http://eureka:Ab9.x_y~z-0123456789@146.88.24.123:8761/eureka/");
    }

    @Test
    void theUsernameCanBeChangedToo() throws IOException {
        assertThat(eurekaUrl(Map.of("EUREKA_USERNAME", "registry", "EUREKA_PASSWORD", "Ab9.x_y~z-0123456789")))
                .isEqualTo("http://registry:Ab9.x_y~z-0123456789@146.88.24.123:8761/eureka/");
    }

    @Test
    void noPasswordLeavesItEmptyNotAPlaceholderInTheUrl() throws IOException {
        // Registration is then refused with 401, which shows in this service's log.
        assertThat(eurekaUrl(Map.of())).isEqualTo("http://eureka:@146.88.24.123:8761/eureka/");
    }

    private static String eurekaUrl(Map<String, Object> serviceEnv) throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        Map<String, Object> platformEnv = new HashMap<>();
        platformEnv.put("EUREKA_DEFAULT_ZONE", PLATFORM_EUREKA_ZONE);
        // Same order as spring.config.import: this service's .env wins over platform.env.
        environment.getPropertySources().addLast(new MapPropertySource("service .env", serviceEnv));
        environment.getPropertySources().addLast(new MapPropertySource("platform.env", platformEnv));
        new YamlPropertySourceLoader().load("application.yml", new ClassPathResource("application.yml"))
                .forEach(environment.getPropertySources()::addLast);

        EurekaClientConfigBean client = Binder.get(environment)
                .bind("eureka.client", EurekaClientConfigBean.class).get();
        return client.getServiceUrl().get("defaultZone");
    }
}
