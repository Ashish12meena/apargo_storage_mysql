package com.apargo.services.storage.application.service;

import com.apargo.services.storage.application.audit.StorageAuditEvents;
import com.apargo.services.storage.application.port.in.command.ProxiedUploadCommand;
import com.apargo.services.storage.application.port.in.result.MediaView;
import com.apargo.services.storage.application.port.out.ClockPort;
import com.apargo.services.storage.application.port.out.ContentInspectorPort;
import com.apargo.services.storage.application.port.out.IdempotencyPort;
import com.apargo.services.storage.application.port.out.IdempotencyPort.StoredResponse;
import com.apargo.services.storage.application.port.out.MediaRepositoryPort;
import com.apargo.services.storage.application.port.out.OutboxPort;
import com.apargo.services.storage.application.port.out.StoragePort;
import com.apargo.services.storage.application.port.out.UploadSessionPort;
import com.apargo.services.storage.domain.media.ContentType;
import com.apargo.services.storage.domain.media.Media;
import com.apargo.services.storage.domain.media.MediaId;
import com.apargo.services.storage.domain.media.MediaType;
import com.apargo.services.storage.domain.media.StorageKey;
import com.apargo.services.storage.domain.shared.ByteSize;
import com.apargo.services.storage.domain.shared.TenantRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** A repeated upload returns the first file, unless that file has been deleted since. */
class MediaUploadReplayTest {

    private static final TenantRef TENANT = new TenantRef(5, 798);
    private static final Instant NOW = Instant.parse("2026-12-28T08:00:00Z");

    private final MediaRepositoryPort files = mock(MediaRepositoryPort.class);
    private final MediaValidationService validation = mock(MediaValidationService.class);
    private final MediaViewMapper views = mock(MediaViewMapper.class);
    private final IdempotencyPort records = mock(IdempotencyPort.class);
    private final MediaUploadService service = new MediaUploadService(mock(StoragePort.class), files,
            mock(UploadSessionPort.class), mock(QuotaApplicationService.class), validation,
            mock(ContentInspectorPort.class), mock(OutboxPort.class), mock(StorageAuditEvents.class),
            mock(ClockPort.class), null, null, views, new IdempotencyGuard(records),
            mock(TransactionTemplate.class));

    private final Media first = storedFile();
    private final MediaView firstView = mock(MediaView.class);

    @BeforeEach
    void theKeyWasUsedBefore() {
        when(records.beginOrReplay(any(), anyString(), anyString()))
                .thenReturn(Optional.of(new StoredResponse(StoredResponse.Status.COMPLETED, 201, "7")));
        when(files.findByIdForTenant(MediaId.of(7), TENANT)).thenReturn(Optional.of(first));
        when(views.toView(first)).thenReturn(firstView);
    }

    @Test
    void theFirstFileIsReturned() {
        assertThat(service.uploadProxied(command())).isSameAs(firstView);
        verifyNoInteractions(validation);
    }

    @Test
    void aDeletedFileIsUploadedAgain() {
        first.softDelete(null, NOW, NOW);
        IllegalStateException uploadStarted = new IllegalStateException("upload started");
        when(validation.validateBeforeUpload(anyString(), anyString(), any())).thenThrow(uploadStarted);

        assertThatThrownBy(() -> service.uploadProxied(command())).isSameAs(uploadStarted);
    }

    private static ProxiedUploadCommand command() {
        return new ProxiedUploadCommand(TENANT, null, "a.pdf", "application/pdf", ByteSize.of(3),
                () -> new ByteArrayInputStream(new byte[3]), "key", false);
    }

    private static Media storedFile() {
        ContentType pdf = ContentType.of("application/pdf", "application/pdf");
        Media media = Media.pending(TENANT, StorageKey.generate(TENANT, MediaType.DOCUMENT, ".pdf"), "a.pdf",
                ByteSize.of(3), pdf, MediaType.DOCUMENT, "session", null, NOW);
        media.assignId(MediaId.of(7));
        media.confirm(ByteSize.of(3), null, pdf, NOW);
        return media;
    }
}
