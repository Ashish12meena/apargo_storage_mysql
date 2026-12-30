package com.apargo.services.storage.config;

import com.apargo.services.storage.config.properties.ApiProperties;
import com.apargo.services.storage.config.properties.AuditProperties;
import com.apargo.services.storage.config.properties.BrandAssetProperties;
import com.apargo.services.storage.config.properties.CorsProperties;
import com.apargo.services.storage.config.properties.MediaValidationProperties;
import com.apargo.services.storage.config.properties.OutboxProperties;
import com.apargo.services.storage.config.properties.ProfileImageProperties;
import com.apargo.services.storage.config.properties.QuotaProperties;
import com.apargo.services.storage.config.properties.RateLimitProperties;
import com.apargo.services.storage.config.properties.RequestLoggingProperties;
import com.apargo.services.storage.config.properties.ScanningProperties;
import com.apargo.services.storage.config.properties.SecurityProperties;
import com.apargo.services.storage.config.properties.StorageProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the typed configuration records.
 *
 * <p>Listed one by one rather than found by {@code @ConfigurationPropertiesScan}: a record missing here
 * fails at startup naming the class, while a scan would silently skip one outside the scanned package.
 */
@Configuration
@EnableConfigurationProperties({
        StorageProperties.class,
        MediaValidationProperties.class,
        ScanningProperties.class,
        QuotaProperties.class,
        ProfileImageProperties.class,
        BrandAssetProperties.class,
        SecurityProperties.class,
        CorsProperties.class,
        RateLimitProperties.class,
        OutboxProperties.class,
        RequestLoggingProperties.class,
        ApiProperties.class,
        AuditProperties.class
})
public class PropertiesConfig {
}