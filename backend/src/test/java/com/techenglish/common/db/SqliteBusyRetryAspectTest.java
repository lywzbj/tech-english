package com.techenglish.common.db;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(SqliteBusyRetryAspectTest.ProbeConfig.class)
class SqliteBusyRetryAspectTest {

    @Autowired
    private RaceProbe probe;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void reset() {
        probe.reset();
    }

    @Test
    void retriesWholeTransactionWhenAnotherWriterCommitsBetweenReadAndWrite() throws Exception {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try {
                probe.readThenInsert("retry-probe");
            } catch (Throwable ex) {
                failure.set(ex);
            }
        }, "sqlite-busy-probe");
        worker.start();

        assertThat(probe.readDone().await(5, TimeUnit.SECONDS)).isTrue();

        String url;
        try (Connection pooled = dataSource.getConnection()) {
            url = pooled.getMetaData().getURL();
        }
        try (Connection external = DriverManager.getConnection(url);
             Statement statement = external.createStatement()) {
            statement.executeUpdate("INSERT INTO schema_version (version, applied_at) VALUES ('external-race', '"
                    + Instant.now() + "')");
        }

        probe.allowWrite().countDown();
        worker.join(10_000);

        assertThat(failure.get()).isNull();
        assertThat(probe.attempts()).isEqualTo(2);
        try (Connection verify = DriverManager.getConnection(url);
             Statement statement = verify.createStatement()) {
            try (var rs = statement.executeQuery(
                    "SELECT count(*) FROM schema_version WHERE version = 'retry-probe'")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }
            try (var rs = statement.executeQuery(
                    "SELECT count(*) FROM schema_version WHERE version = 'external-race'")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }
        }
    }

    @TestConfiguration
    static class ProbeConfig {
        @Bean
        RaceProbe raceProbe() {
            return new RaceProbe();
        }
    }

    static class RaceProbe {
        @PersistenceContext
        private EntityManager entityManager;

        final AtomicInteger attempts = new AtomicInteger();
        volatile CountDownLatch readDone;
        volatile CountDownLatch allowWrite;

        void reset() {
            attempts.set(0);
            readDone = new CountDownLatch(1);
            allowWrite = new CountDownLatch(1);
        }

        CountDownLatch readDone() {
            return readDone;
        }

        CountDownLatch allowWrite() {
            return allowWrite;
        }

        int attempts() {
            return attempts.get();
        }

        @Transactional
        public void readThenInsert(String version) throws InterruptedException {
            entityManager.createNativeQuery("SELECT count(*) FROM schema_version").getSingleResult();
            int attempt = attempts.incrementAndGet();
            if (attempt == 1) {
                readDone.countDown();
                assertThat(allowWrite.await(5, TimeUnit.SECONDS)).isTrue();
            }
            entityManager.createNativeQuery(
                            "INSERT INTO schema_version (version, applied_at) VALUES (?, ?)")
                    .setParameter(1, version)
                    .setParameter(2, Instant.now().toString())
                    .executeUpdate();
            entityManager.flush();
        }
    }
}
