package com.apargo.services.storage.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.RandomValuePropertySource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.cloud.commons.util.InetUtils;
import org.springframework.cloud.commons.util.InetUtilsProperties;
import org.springframework.cloud.netflix.eureka.EurekaClientConfigBean;
import org.springframework.cloud.netflix.eureka.EurekaInstanceConfigBean;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Storage registers in Eureka as storage-service, so template, contact and messaging find it by name
 * (doc 106). Reads this service's own application.yml and binds it as the Eureka client does,
 * without connecting to a Eureka server.
 */
class EurekaRegistrationSettingsTest {

    @Test
    void registersAsStorageServiceWithAUniqueIdPerCopyAndReadsNoRegistry() throws IOException {
        StandardEnvironment environment = environment();

        EurekaClientConfigBean client = Binder.get(environment)
                .bind("eureka.client", EurekaClientConfigBean.class).get();
        assertThat(client.isEnabled()).isTrue();
        assertThat(client.isRegisterWithEureka()).isTrue();
        assertThat(client.isFetchRegistry()).as("storage calls no other service").isFalse();
        assertThat(client.getServiceUrl()).containsEntry("defaultZone", "http://146.88.24.123:8761/eureka/");

        EurekaInstanceConfigBean first = instance(environment);
        EurekaInstanceConfigBean second = instance(environment);
        assertThat(environment.getProperty("spring.application.name")).isEqualTo("storage-service");
        assertThat(first.isPreferIpAddress()).isTrue();
        assertThat(first.getInstanceId()).startsWith("storage-service:");
        assertThat(second.getInstanceId()).as("each copy its own id").isNotEqualTo(first.getInstanceId());
    }

    @Test
    void theEurekaAddressComesFromTheEnvironmentWhenSet() throws IOException {
        StandardEnvironment environment = environment();
        environment.getSystemProperties().put("EUREKA_DEFAULT_ZONE", "http://10.0.0.9:8761/eureka/");
        try {
            EurekaClientConfigBean client = Binder.get(environment)
                    .bind("eureka.client", EurekaClientConfigBean.class).get();
            assertThat(client.getServiceUrl()).containsEntry("defaultZone", "http://10.0.0.9:8761/eureka/");
        } finally {
            environment.getSystemProperties().remove("EUREKA_DEFAULT_ZONE");
        }
    }

    private static EurekaInstanceConfigBean instance(StandardEnvironment environment) {
        EurekaInstanceConfigBean instance = new EurekaInstanceConfigBean(new InetUtils(new InetUtilsProperties()));
        return Binder.get(environment).bind("eureka.instance", org.springframework.boot.context.properties.bind.Bindable
                .ofInstance(instance)).get();
    }

    private static StandardEnvironment environment() throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        List<PropertySource<?>> yaml = new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"));
        yaml.forEach(environment.getPropertySources()::addLast);
        environment.getPropertySources().addLast(new RandomValuePropertySource());
        return environment;
    }
}
