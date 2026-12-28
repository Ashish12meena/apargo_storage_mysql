package com.apargo.services.storage.application.port.in;

import com.apargo.services.storage.application.port.in.command.DeleteMediaCommand;
import com.apargo.services.storage.application.port.in.command.RestoreMediaCommand;
import com.apargo.services.storage.application.port.in.result.MediaView;

/**
 * Deletion. Soft delete and physical removal are separate steps: deleting the file inside the request
 * transaction risks a rollback after the file is already gone.
 */
public interface DeleteMediaUseCase {

    /** ACTIVE → DELETED, releases quota, emits {@code media.deleted}. Idempotent. */
    void delete(DeleteMediaCommand command);

    /** DELETED → ACTIVE within the grace period. */
    MediaView restore(RestoreMediaCommand command);
}
