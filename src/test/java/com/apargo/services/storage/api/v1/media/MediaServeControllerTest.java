package com.apargo.services.storage.api.v1.media;

import com.apargo.services.storage.api.security.MediaAccessGuard;
import com.apargo.services.storage.api.security.Scope;
import com.apargo.services.storage.api.security.TenantContext;
import com.apargo.services.storage.api.security.TenantPrincipal;
import com.apargo.services.storage.application.port.out.MediaRepositoryPort;
import com.apargo.services.storage.application.port.out.StoragePort;
import com.apargo.services.storage.domain.exception.ServiceBusyException;
import com.apargo.services.storage.domain.media.ContentType;
import com.apargo.services.storage.domain.media.Media;
import com.apargo.services.storage.domain.media.MediaId;
import com.apargo.services.storage.domain.media.MediaType;
import com.apargo.services.storage.domain.media.StorageKey;
import com.apargo.services.storage.domain.shared.Actor;
import com.apargo.services.storage.domain.shared.ByteSize;
import com.apargo.services.storage.domain.shared.TenantRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ContentDisposition;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class MediaServeControllerTest {

    private static final TenantRef TENANT = new TenantRef(5, 798);
    private static final int MAX_STREAMS = 32;
    private static final byte[] CONTENT = new byte[100];

    private final StoragePort storage = mock(StoragePort.class);
    private final MediaRepositoryPort files = mock(MediaRepositoryPort.class);
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new MediaServeController(storage, files, new MediaAccessGuard(files))).build();

    @BeforeEach
    void aStoredFile() {
        signIn();
        when(storage.read(any())).thenAnswer(call -> new ByteArrayInputStream(CONTENT));
        when(storage.readRange(any(), anyLong(), anyInt())).thenAnswer(call -> new byte[call.getArgument(2)]);
        file("offer é (final).pdf", "application/pdf");
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void theDownloadKeepsTheFileName() throws Exception {
        MockHttpServletResponse response = serve(null);

        assertThat(ContentDisposition.parse(response.getHeader("Content-Disposition")).getFilename())
                .isEqualTo("offer é (final).pdf");
    }

    @Test
    void theTypeIsTheOneFoundAtUploadNotGuessedFromTheName() throws Exception {
        file("notes.odd", "text/plain");

        assertThat(serve(null).getContentType()).isEqualTo("text/plain");
    }

    @Test
    void aRangeIsServed() throws Exception {
        MockHttpServletResponse response = serve("bytes=10-19");

        assertThat(response.getStatus()).isEqualTo(206);
        assertThat(response.getHeader("Content-Range")).isEqualTo("bytes 10-19/100");
        assertThat(response.getContentAsByteArray()).hasSize(10);
    }

    @Test
    void aRangePastTheEndIsRefused() throws Exception {
        for (String range : List.of("bytes=100-", "bytes=500-600")) {
            MockHttpServletResponse response = serve(range);

            assertThat(response.getStatus()).as(range).isEqualTo(416);
            assertThat(response.getHeader("Content-Range")).isEqualTo("bytes */100");
        }
    }

    /** The place in the queue is held until the file has been sent, and is free again afterwards. */
    @Test
    void onlyTheAllowedNumberOfFilesIsSentAtOnce() throws Exception {
        CountDownLatch sending = new CountDownLatch(MAX_STREAMS);
        CountDownLatch finish = new CountDownLatch(1);
        when(storage.read(any())).thenAnswer(call -> new SlowStream(sending, finish));

        ExecutorService readers = Executors.newFixedThreadPool(MAX_STREAMS);
        try {
            List<Future<Integer>> downloads = new ArrayList<>();
            for (int i = 0; i < MAX_STREAMS; i++) {
                downloads.add(readers.submit(() -> {
                    signIn();
                    return serve(null).getStatus();
                }));
            }
            assertThat(sending.await(20, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> serve(null)).hasCauseInstanceOf(ServiceBusyException.class);

            finish.countDown();
            for (Future<Integer> download : downloads) {
                assertThat(download.get(20, TimeUnit.SECONDS)).isEqualTo(200);
            }
            assertThat(serve(null).getStatus()).isEqualTo(200);
        } finally {
            finish.countDown();
            readers.shutdownNow();
        }
    }

    @Test
    void aFailedDownloadGivesItsPlaceBack() throws Exception {
        when(storage.read(any())).thenThrow(new IllegalStateException("disk error"));
        for (int i = 0; i < MAX_STREAMS + 1; i++) {
            assertThatThrownBy(() -> serve(null)).hasRootCauseMessage("disk error");
        }
    }

    private MockHttpServletResponse serve(String range) throws Exception {
        var request = get("/api/v1/media/serve/org-5/proj-798/document/a.pdf");
        return mvc.perform(range == null ? request : request.header("Range", range)).andReturn().getResponse();
    }

    private static void signIn() {
        TenantContext.set(new TenantPrincipal(TENANT, "gateway", Set.of(Scope.MEDIA_READ), null,
                Actor.ActorType.SERVICE, false));
    }

    private void file(String name, String type) {
        StorageKey key = new StorageKey("org-5/proj-798/document/a.pdf");
        ContentType detected = ContentType.of("application/octet-stream", type);
        Media media = Media.pending(TENANT, key, name, ByteSize.of(CONTENT.length), detected,
                MediaType.DOCUMENT, "session", null, Instant.now());
        media.assignId(MediaId.of(1));
        media.confirm(ByteSize.of(CONTENT.length), null, detected, Instant.now());
        when(files.findByStorageKeyForTenant(any(), any())).thenReturn(Optional.of(media));
        when(storage.head(any())).thenReturn(Optional.of(new StoragePort.StoredObject(key,
                ByteSize.of(CONTENT.length), "application/guessed", "etag", null, Instant.now())));
    }

    private static final class SlowStream extends InputStream {

        private final CountDownLatch sending;
        private final CountDownLatch finish;
        private boolean started;
        private int left = CONTENT.length;

        private SlowStream(CountDownLatch sending, CountDownLatch finish) {
            this.sending = sending;
            this.finish = finish;
        }

        @Override
        public int read() {
            if (!started) {
                started = true;
                sending.countDown();
                try {
                    finish.await(20, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return left-- > 0 ? 0 : -1;
        }
    }
}
