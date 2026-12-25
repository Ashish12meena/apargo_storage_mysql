package com.apargo.services.storage.application.service;

import com.apargo.services.storage.config.properties.ProfileImageProperties;
import com.apargo.services.storage.domain.profile.ProfileImageId;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Ties a profile image to its owner without a table and without showing the user id: the id carries an HMAC of
 * its random part and the user id. A plain hash would not do, since user ids are small numbers anyone can try.
 */
@Component
public class ProfileImageSigner {

    private static final String ALGORITHM = "HmacSHA256";
    private static final int SIGNATURE_BYTES = 16;

    private final ProfileImageProperties properties;

    public ProfileImageSigner(ProfileImageProperties properties) {
        this.properties = properties;
    }

    public ProfileImageId issue(long userId, String extension) {
        String random = UUID.randomUUID().toString().replace("-", "");
        return new ProfileImageId(random, sign(random, userId), extension);
    }

    public boolean isOwner(ProfileImageId id, long userId) {
        return MessageDigest.isEqual(id.signature().getBytes(StandardCharsets.US_ASCII),
                sign(id.random(), userId).getBytes(StandardCharsets.US_ASCII));
    }

    private String sign(String random, long userId) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(properties.secret().getBytes(StandardCharsets.UTF_8), ALGORITHM));
            byte[] full = mac.doFinal(("profile-image:" + random + ":" + userId).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(full, 0, SIGNATURE_BYTES);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is not available", e);
        }
    }
}
