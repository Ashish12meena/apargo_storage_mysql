package com.apargo.services.storage.application.port.in.command;

import com.apargo.services.storage.domain.shared.Actor;
import com.apargo.services.storage.domain.shared.ByteSize;
import com.apargo.services.storage.domain.shared.TenantRef;

import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.function.Supplier;

/**
 * Small-file upload where the bytes pass through this service.
 *
 * <p>Content is a {@code Supplier<InputStream>} rather than a {@code MultipartFile}: it keeps the servlet
 * type out of the application layer and can be opened twice, once for the type check and once to store.
 *
 * @param quotaOverdraft count the bytes against the quota but never refuse them for it
 *                       ({@code X-Quota-Policy: overdraft}, scope {@code quota:overdraft})
 * @throws UncheckedIOException from {@code content.get()} if the stream cannot be opened
 */
public record ProxiedUploadCommand(
        TenantRef tenant,
        Actor actor,
        String originalFilename,
        String declaredContentType,
        ByteSize size,
        Supplier<InputStream> content,
        String idempotencyKey,
        boolean quotaOverdraft) {
}
