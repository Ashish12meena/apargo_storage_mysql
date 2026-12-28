package com.apargo.services.storage.domain.media;

/**
 * Public identifier of a media object: the auto-increment row id. It can be guessed, but every lookup is
 * tenant-scoped, so guessing gives 404s and only reveals how many files exist.
 */
public record MediaId(long value) {

    public MediaId {
        if (value <= 0) {
            throw new IllegalArgumentException("mediaId must be positive");
        }
    }

    public static MediaId of(long value) {
        return new MediaId(value);
    }

    public static MediaId parse(String raw) {
        try {
            return new MediaId(Long.parseLong(raw));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("mediaId is not a number");
        }
    }

    public String asString() {
        return Long.toString(value);
    }
}
