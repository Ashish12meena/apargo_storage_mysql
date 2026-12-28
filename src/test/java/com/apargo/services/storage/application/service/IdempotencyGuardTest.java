package com.apargo.services.storage.application.service;

import com.apargo.services.storage.application.port.out.IdempotencyPort;
import com.apargo.services.storage.application.port.out.IdempotencyPort.StoredResponse;
import com.apargo.services.storage.domain.exception.RequestInProgressException;
import com.apargo.services.storage.domain.shared.TenantRef;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What a caller gets for a first upload, a repeated one, and one that failed half way. */
class IdempotencyGuardTest {

    private static final TenantRef TENANT = new TenantRef(5, 798);

    private final IdempotencyPort records = mock(IdempotencyPort.class);
    private final IdempotencyGuard guard = new IdempotencyGuard(records);
    private final AtomicInteger uploads = new AtomicInteger();

    private String upload() {
        return guard.execute(TENANT, "key", "hash", id -> Optional.of("stored " + id), () -> {
            uploads.incrementAndGet();
            return new IdempotencyGuard.Recorded<>("7", "uploaded");
        });
    }

    private void recordIs(StoredResponse.Status status) {
        when(records.beginOrReplay(any(), anyString(), anyString()))
                .thenReturn(Optional.of(new StoredResponse(status, 201, "7")));
    }

    @Test
    void theFirstUploadRunsAndIsRecorded() {
        when(records.beginOrReplay(any(), anyString(), anyString())).thenReturn(Optional.empty());

        assertThat(upload()).isEqualTo("uploaded");
        verify(records).complete(TENANT, "key", 201, "7");
    }

    @Test
    void aRepeatIsAnsweredFromTheFirstOne() {
        recordIs(StoredResponse.Status.COMPLETED);

        assertThat(upload()).isEqualTo("stored 7");
        assertThat(uploads).hasValue(0);
    }

    @Test
    void aRepeatWhileTheFirstOneRunsIsRefused() {
        recordIs(StoredResponse.Status.IN_PROGRESS);

        assertThatThrownBy(this::upload).isInstanceOf(RequestInProgressException.class);
        assertThat(uploads).hasValue(0);
    }

    @Test
    void aFailedUploadFreesItsKeyAndKeepsItsOwnError() {
        when(records.beginOrReplay(any(), anyString(), anyString())).thenReturn(Optional.empty());
        doThrow(new IllegalStateException("database gone")).when(records).fail(any(), anyString(), anyString());
        IllegalArgumentException refused = new IllegalArgumentException("refused");

        assertThatThrownBy(() -> guard.execute(TENANT, "key", "hash", id -> Optional.empty(), () -> {
            throw refused;
        })).isSameAs(refused);
        verify(records).fail(eq(TENANT), eq("key"), anyString());
    }

    /** An error here would make the caller store the file a second time. */
    @Test
    void aStoredFileIsReturnedEvenWhenItsResultCannotBeRecorded() {
        when(records.beginOrReplay(any(), anyString(), anyString())).thenReturn(Optional.empty());
        doThrow(new IllegalStateException("database gone"))
                .when(records).complete(any(), anyString(), anyInt(), anyString());

        assertThat(upload()).isEqualTo("uploaded");
        verify(records, never()).fail(any(), anyString(), anyString());
    }
}
