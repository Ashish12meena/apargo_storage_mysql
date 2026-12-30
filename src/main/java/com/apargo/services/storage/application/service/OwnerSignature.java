package com.apargo.services.storage.application.service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Ties a public image id to its owner without a table and without showing the owner. A plain hash would not do,
 * since user and organisation ids are small numbers anyone can try.
 */
final class OwnerSignature {

    private static final String ALGORITHM = "HmacSHA256";
    private static final int SIGNATURE_BYTES = 16;

    private OwnerSignature() {
    }

    /** @param kind keeps the signatures of different kinds of image apart, even with the same secret */
    static String of(String secret, String kind, String random, long ownerId) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            byte[] full = mac.doFinal((kind + ":" + random + ":" + ownerId).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(full, 0, SIGNATURE_BYTES);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is not available", e);
        }
    }

    static boolean same(String expected, String actual) {
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                actual.getBytes(StandardCharsets.US_ASCII));
    }
}
