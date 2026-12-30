package com.apargo.services.storage.domain.brand;

import com.apargo.services.storage.domain.media.StorageKey;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Public id of an organisation's brand image: {@code {random}-{signature}.{ext}}, also its file name in storage.
 * It does not show the organisation; the signature proves the owner only to this service
 * ({@code BrandAssetSigner}). The extension is the detected type, so an image is served without a database row.
 */
public record BrandAssetId(String random, String signature, String extension) {

    private static final String FOLDER = "brand-assets/";
    private static final Pattern FORMAT = Pattern.compile("([0-9a-f]{32})-([0-9a-f]{32})\\.(jpg|png|webp|ico)");
    private static final Map<String, String> TYPE_BY_EXTENSION = Map.of(
            "jpg", "image/jpeg", "png", "image/png", "webp", "image/webp", "ico", "image/vnd.microsoft.icon");

    /** Empty when the text is not an id this service could have issued. */
    public static Optional<BrandAssetId> parse(String value) {
        Matcher matcher = FORMAT.matcher(value == null ? "" : value);
        return matcher.matches()
                ? Optional.of(new BrandAssetId(matcher.group(1), matcher.group(2), matcher.group(3)))
                : Optional.empty();
    }

    /** The extension for a detected image type; empty = no brand image may have this type. */
    public static Optional<String> extensionFor(String contentType) {
        return TYPE_BY_EXTENSION.entrySet().stream()
                .filter(entry -> entry.getValue().equals(contentType))
                .map(Map.Entry::getKey)
                .findFirst();
    }

    public String value() {
        return random + "-" + signature + "." + extension;
    }

    public String contentType() {
        return TYPE_BY_EXTENSION.get(extension);
    }

    /** Outside every {@code org-*} folder, so the orphan clean-up and tenant teardown never list it. */
    public StorageKey storageKey() {
        return new StorageKey(FOLDER + value());
    }
}
