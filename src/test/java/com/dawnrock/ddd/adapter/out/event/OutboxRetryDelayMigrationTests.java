package com.dawnrock.ddd.adapter.out.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * V8 (#298) sobre un outbox con filas de todos los estados: se migra a V7 con el {@code target} de Flyway, se insertan y
 * se migra a V8. Base H2 propia en modo PostgreSQL, con el mismo SQL que en Neon.
 */
class OutboxRetryDelayMigrationTests {

    private static final OffsetDateTime WHEN = OffsetDateTime.parse("2026-12-01T10:00:00Z");

    private final DriverManagerDataSource database = new DriverManagerDataSource("jdbc:h2:mem:outbox-v8-"
            + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1");
    private final JdbcTemplate jdbc = new JdbcTemplate(database);

    @Test
    @DisplayName("V8 conserva las filas: solo la que estaba a medio reintentar tiene fecha de siguiente intento, ya vencida")
    void v8KeepsTheRowsAndOnlyTheOneBeingRetriedGetsAnOverdueNextAttempt() {
        Flyway.configure().dataSource(database).target("7").load().migrate();
        row("pending", null, 0, null);
        row("published", WHEN, 1, null);
        row("retrying", null, 2, null);
        row("failed", null, 5, WHEN);

        Flyway.configure().dataSource(database).load().migrate();

        assertThat(nextAttemptOf("pending")).isNull();
        assertThat(nextAttemptOf("published")).isNull();
        assertThat(nextAttemptOf("retrying")).isEqualTo(WHEN.toInstant());
        assertThat(nextAttemptOf("failed")).isNull();
        assertThat(jdbc.queryForObject("select count(*) from domain_event_outbox", Integer.class)).isEqualTo(4);
    }

    private void row(String type, OffsetDateTime publishedAt, int attempts, OffsetDateTime failedAt) {
        jdbc.update("insert into domain_event_outbox (event_type, account_id, payload, occurred_on, recorded_at,"
                + " published_at, attempts, failed_at) values (?, ?, '{}', ?, ?, ?, ?, ?)",
                type, UUID.randomUUID(), WHEN, WHEN, publishedAt, attempts, failedAt);
    }

    private Instant nextAttemptOf(String type) {
        List<OffsetDateTime> found = jdbc.query(
                "select next_attempt_at from domain_event_outbox where event_type = ?",
                (row, number) -> row.getObject(1, OffsetDateTime.class), type);
        return found.getFirst() == null ? null : found.getFirst().toInstant();
    }
}
