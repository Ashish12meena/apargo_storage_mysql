package com.apargo.services.storage.application.port.out;

import com.apargo.services.storage.domain.media.ContentType;

/**
 * Determines what a file actually is, from its leading bytes. The {@code Content-Type} the client sends
 * is only a claim: HTML labelled {@code image/png} must not be stored as an image.
 */
public interface ContentInspectorPort {

    /**
     * @param header       leading bytes, up to the configured inspection window
     * @param declaredType what the client claimed
     * @param filename     original filename — a weak secondary hint only
     */
    ContentType inspect(byte[] header, String declaredType, String filename);
}
