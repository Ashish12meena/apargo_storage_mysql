package com.apargo.services.storage.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.apargo.services.storage.config.properties.ProfileImageProperties;
import com.apargo.services.storage.domain.profile.ProfileImageId;
import org.junit.jupiter.api.Test;

class ProfileImageSignerTest {

    /** Signature computed outside this service: pictures already uploaded must stay deletable by their owner. */
    @Test
    void theSignatureOfExistingPicturesDoesNotChange() {
        var signer = new ProfileImageSigner(
                new ProfileImageProperties("test-secret-0123456789-0123456789-abc", "http://h", 1));
        var id = new ProfileImageId("0123456789abcdef0123456789abcdef", "dccb573a13eea1bfab7e029f10d6a4ff", "png");

        assertThat(signer.isOwner(id, 940)).isTrue();
        assertThat(signer.isOwner(id, 941)).isFalse();
    }
}
