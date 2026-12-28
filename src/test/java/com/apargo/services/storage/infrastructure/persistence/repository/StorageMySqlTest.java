package com.apargo.services.storage.infrastructure.persistence.repository;

import com.apargo.services.storage.application.port.out.IdempotencyPort.StoredResponse;
import com.apargo.services.storage.application.service.IdempotencyGuard;
import com.apargo.services.storage.domain.exception.IdempotencyConflictException;
import com.apargo.services.storage.domain.exception.RequestInProgressException;
import com.apargo.services.storage.domain.shared.TenantRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.json.AutoConfigureJson;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The parts only a real MySQL can prove. Starting at all is the first check: the tables come from the Flyway
 * migrations and Hibernate validates the entities against them, as in the prod profile.
 *
 * <p>Needs a private MySQL, never a shared one; skipped without the property. It uses its own schema,
 * {@code nc_test_storage}:
 * <pre>
 * ./mvnw test -Dtest=StorageMySqlTest -Dstorage.mysql.url=jdbc:mysql://127.0.0.1:3407/
 * </pre>
 */
@EnabledIfSystemProperty(named = "storage.mysql.url", matches = ".+")
@DataJpaTest(properties = {
        "spring.datasource.username=${storage.mysql.user:root}",
        "spring.datasource.password=${storage.mysql.password:}",
        "spring.datasource.hikari.minimum-idle=1",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@AutoConfigureJson
@Import({IdempotencyAdapter.class, OutboxAdapter.class, IdempotencyGuard.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class StorageMySqlTest {

    private static final TenantRef TENANT = new TenantRef(5, 798);
    private static final String HASH = "a".repeat(64);

    @Autowired
    private IdempotencyAdapter records;
    @Autowired
    private IdempotencyGuard guard;
    @Autowired
    private OutboxAdapter outbox;
    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getProperty("storage.mysql.url")
                + "nc_test_storage?createDatabaseIfNotExist=true");
    }

    @BeforeEach
    void empty() {
        jdbc.update("DELETE FROM idempotency_record");
        jdbc.update("DELETE FROM outbox_event");
    }

    @Test
    void theMigrationHistoryHasItsOwnTable() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM storage_flyway_schema_history WHERE success = 1",
                Integer.class)).isGreaterThanOrEqualTo(9);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = DATABASE() AND table_name = 'flyway_schema_history'", Integer.class))
                .isZero();
    }

    @Test
    void aRepeatedUploadRunsOnce() {
        AtomicInteger uploads = new AtomicInteger();

        assertThat(upload("key", uploads)).isEqualTo("uploaded");
        assertThat(upload("key", uploads)).isEqualTo("stored 7");
        assertThat(upload("key", uploads)).isEqualTo("stored 7");
        assertThat(uploads).hasValue(1);
    }

    @Test
    void theSameKeyForAnotherFileOrProject() {
        upload("key", new AtomicInteger());

        assertThatThrownBy(() -> records.beginOrReplay(TENANT, "key", "b".repeat(64)))
                .isInstanceOf(IdempotencyConflictException.class);
        assertThat(records.beginOrReplay(new TenantRef(5, 799), "key", "b".repeat(64))).isEmpty();
    }

    @Test
    void simultaneousUploadsRunOnceAndTheOthersAreToldToWait() throws Exception {
        for (int round = 0; round < 10; round++) {
            String key = "key-" + round;
            AtomicInteger uploads = new AtomicInteger();
            List<Object> answers = together(6, () -> guard.execute(TENANT, key, HASH,
                    id -> Optional.of("stored " + id), () -> {
                        uploads.incrementAndGet();
                        pause(100);
                        return new IdempotencyGuard.Recorded<>("7", "uploaded");
                    }));

            assertThat(uploads).hasValue(1);
            assertThat(answers).filteredOn("uploaded"::equals).hasSize(1);
            assertThat(answers).filteredOn(a -> !"uploaded".equals(a)).hasSize(5)
                    .allMatch(a -> a instanceof RequestInProgressException || "stored 7".equals(a));
        }
    }

    @Test
    void aFailedUploadCanBeRetriedAtOnce() {
        assertThatThrownBy(() -> guard.execute(TENANT, "key", HASH, id -> Optional.empty(), () -> {
            throw new IllegalStateException("disk full");
        })).hasMessage("disk full");

        assertThat(upload("key", new AtomicInteger())).isEqualTo("uploaded");
    }

    /** Several retries arrive together after a restart; one of them takes the key. */
    @Test
    void anUploadCutOffByAStopFreesItsKeyAfterFiveMinutes() throws Exception {
        records.beginOrReplay(TENANT, "key", HASH);
        age("key", 4);
        assertThat(records.beginOrReplay(TENANT, "key", HASH))
                .get().extracting(StoredResponse::status).isEqualTo(StoredResponse.Status.IN_PROGRESS);

        age("key", 6);
        List<Object> answers = together(6, () -> records.beginOrReplay(TENANT, "key", HASH).isEmpty());
        assertThat(answers).filteredOn(Boolean.TRUE::equals).hasSize(1);
        assertThat(answers).filteredOn(Boolean.FALSE::equals).hasSize(5);
    }

    @Test
    void anExpiredRecordIsNotReplayed() {
        upload("key", new AtomicInteger());
        jdbc.update("UPDATE idempotency_record SET expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 MINUTE");

        assertThat(upload("key", new AtomicInteger())).isEqualTo("uploaded");
    }

    @Test
    void anEventIsHandedOutOnceAndAgainWhenTheServiceStoppedWhileHandlingIt() {
        event("PENDING", "UTC_TIMESTAMP(6)");
        assertThat(outbox.claimBatch(10)).hasSize(1);
        assertThat(outbox.claimBatch(10)).as("still being handled").isEmpty();

        jdbc.update("UPDATE outbox_event SET next_retry_at = next_retry_at - INTERVAL 11 MINUTE");
        var again = outbox.claimBatch(10);
        assertThat(again).hasSize(1);

        outbox.markDispatched(again.get(0).id());
        jdbc.update("UPDATE outbox_event SET next_retry_at = next_retry_at - INTERVAL 11 MINUTE");
        assertThat(outbox.claimBatch(10)).as("done").isEmpty();
    }

    @Test
    void aFailedEventWaitsForItsRetryAndADeadOneIsLeftAlone() {
        event("PENDING", "UTC_TIMESTAMP(6) + INTERVAL 1 MINUTE");
        event("FAILED", "UTC_TIMESTAMP(6) - INTERVAL 1 HOUR");

        assertThat(outbox.claimBatch(10)).isEmpty();
    }

    private String upload(String key, AtomicInteger uploads) {
        return guard.execute(TENANT, key, HASH, id -> Optional.of("stored " + id), () -> {
            uploads.incrementAndGet();
            return new IdempotencyGuard.Recorded<>("7", "uploaded");
        });
    }

    private void age(String key, int minutes) {
        jdbc.update("UPDATE idempotency_record SET created_at = UTC_TIMESTAMP(6) - INTERVAL ? MINUTE "
                + "WHERE idempotency_key = ?", minutes, key);
    }

    private void event(String status, String nextRetryAt) {
        jdbc.update("INSERT INTO outbox_event (aggregate_type, aggregate_id, event_type, payload, status, attempts, "
                + "next_retry_at, created_at) VALUES ('MEDIA', '1', 'media.deleted', '{}', ?, 0, "
                + nextRetryAt + ", UTC_TIMESTAMP(6))", status);
    }

    /** Runs the call in {@code n} threads at once; an exception is its answer. */
    private static List<Object> together(int n, java.util.concurrent.Callable<Object> call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Object>> calls = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                calls.add(pool.submit(() -> {
                    go.await();
                    try {
                        return call.call();
                    } catch (Exception e) {
                        return e;
                    }
                }));
            }
            go.countDown();
            List<Object> answers = new ArrayList<>();
            for (Future<Object> c : calls) {
                answers.add(c.get());
            }
            return answers;
        } finally {
            pool.shutdownNow();
        }
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
