package com.apargo.services.storage.domain.profile;

import com.apargo.services.storage.domain.media.StorageKey;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Public id of a user's profile image: {@code {random}-{signature}.{ext}}, also its file name in storage.
 *
 * <p>Shown to anyone who sees the image, so it says nothing about the user: the signature proves the owner
 * only to this service ({@code ProfileImageSigner}). The extension is the detected type, so an image can be
 * served without a database row.
 */
public record ProfileImageId(String random, String signature, String extension) {

    private static final String FOLDER = "profile-images/";
    private static final Pattern FORMAT = Pattern.compile("([0-9a-f]{32})-([0-9a-f]{32})\\.(jpg|png|webp)");
    private static final Map<String, String> EXTENSION_BY_TYPE = Map.of(
            "image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

    /** Empty when the text is not an id this service could have issued. */
    public static Optional<ProfileImageId> parse(String value) {
        Matcher matcher = FORMAT.matcher(value == null ? "" : value);
        return matcher.matches()
                ? Optional.of(new ProfileImageId(matcher.group(1), matcher.group(2), matcher.group(3)))
                : Optional.empty();
    }

    /** The extension for an allowed image type; empty = this type is not accepted as a profile image. */
    public static Optional<String> extensionFor(String contentType) {
        return Optional.ofNullable(EXTENSION_BY_TYPE.get(contentType));
    }

    public String value() {
        return random + "-" + signature + "." + extension;
    }

    public String contentType() {
        return "jpg".equals(extension) ? "image/jpeg" : "image/" + extension;
    }

    /** Outside every {@code org-*} folder, so the orphan clean-up and tenant teardown never list it. */
    public StorageKey storageKey() {
        return new StorageKey(FOLDER + value());
    }
}
