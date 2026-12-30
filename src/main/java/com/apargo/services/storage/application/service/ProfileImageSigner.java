package com.apargo.services.storage.application.service;

import com.apargo.services.storage.config.properties.ProfileImageProperties;
import com.apargo.services.storage.domain.profile.ProfileImageId;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Issues profile image ids and checks their owner, the user. */
@Component
public class ProfileImageSigner {

    private static final String KIND = "profile-image";

    private final ProfileImageProperties properties;

    public ProfileImageSigner(ProfileImageProperties properties) {
        this.properties = properties;
    }

    public ProfileImageId issue(long userId, String extension) {
        String random = UUID.randomUUID().toString().replace("-", "");
        return new ProfileImageId(random, sign(random, userId), extension);
    }

    public boolean isOwner(ProfileImageId id, long userId) {
        return OwnerSignature.same(sign(id.random(), userId), id.signature());
    }

    private String sign(String random, long userId) {
        return OwnerSignature.of(properties.secret(), KIND, random, userId);
    }
}
