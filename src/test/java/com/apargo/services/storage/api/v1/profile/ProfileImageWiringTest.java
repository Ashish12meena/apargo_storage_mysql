package com.apargo.services.storage.api.v1.profile;

import static org.assertj.core.api.Assertions.assertThat;

import com.apargo.services.storage.api.error.ErrorResponseWriter;
import com.apargo.services.storage.api.security.ApiKeyAuthenticator;
import com.apargo.services.storage.api.v1.brand.BrandAssetController;
import com.apargo.services.storage.application.port.out.ContentInspectorPort;
import com.apargo.services.storage.application.port.out.RateLimiterPort;
import com.apargo.services.storage.application.port.out.StoragePort;
import com.apargo.services.storage.application.service.BrandAssetService;
import com.apargo.services.storage.application.service.BrandAssetSigner;
import com.apargo.services.storage.application.service.ProfileImageService;
import com.apargo.services.storage.application.service.ProfileImageSigner;
import com.apargo.services.storage.config.PropertiesConfig;
import com.apargo.services.storage.config.SecurityConfig;
import com.apargo.services.storage.config.properties.BrandAssetProperties;
import com.apargo.services.storage.config.properties.ProfileImageProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;

/** The service still starts when the two profile image settings are not set, with the user and
 * organisation filters in the chain. */
class ProfileImageWiringTest {

    @Test
    void startsWithoutItsSettings() {
        new ApplicationContextRunner()
                .withInitializer(context -> {
                    try {
                        new YamlPropertySourceLoader().load("application.yml", new ClassPathResource("application.yml"))
                                .forEach(context.getEnvironment().getPropertySources()::addLast);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                })
                .withPropertyValues("PROFILE_IMAGE_SECRET=", "PROFILE_IMAGE_BASE_URL=")
                .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
                .withBean(ErrorResponseWriter.class, () -> new ErrorResponseWriter(new ObjectMapper()))
                .withBean(StoragePort.class, () -> Mockito.mock(StoragePort.class))
                .withBean(ContentInspectorPort.class, () -> Mockito.mock(ContentInspectorPort.class))
                .withBean(RateLimiterPort.class, () -> Mockito.mock(RateLimiterPort.class))
                .withUserConfiguration(PropertiesConfig.class, SecurityConfig.class, ApiKeyAuthenticator.class,
                        ProfileImageSigner.class, ProfileImageService.class, ProfileImageController.class,
                        BrandAssetSigner.class, BrandAssetService.class, BrandAssetController.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasBean("profileImageUserFilterRegistration");
                    assertThat(context.getBean(ProfileImageProperties.class).configured()).isFalse();
                    assertThat(context).hasBean("brandAssetOrgFilterRegistration");
                    assertThat(context.getBean(BrandAssetProperties.class).configured()).isFalse();
                });
    }
}
