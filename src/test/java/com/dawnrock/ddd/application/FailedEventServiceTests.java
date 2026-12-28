package com.dawnrock.ddd.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.dawnrock.ddd.adapter.out.persistence.PersistenceTestAdapters;

@DisplayName("Eventos sin entregar")
@ExtendWith(OutputCaptureExtension.class)
class FailedEventServiceTests {

    private static final Caller ADMIN = Caller.administrator("admin");
    private static final Caller CUSTOMER = Caller.customer("ada");
    private static final Instant WHEN = Instant.parse("2026-12-28T10:00:00Z");
    private static final UUID ACCOUNT = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final InMemoryFailedEvents events = new InMemoryFailedEvents();
    private final FailedEventService service = new FailedEventService(events, PersistenceTestAdapters.unitOfWork());

    @Test
    @DisplayName("Sin eventos sin entregar, el resumen está vacío")
    void withoutUndeliveredEventsTheSummaryIsEmpty() {
        FailedEventsSummary summary = service.failedEvents(ADMIN);

        assertThat(summary.none()).isTrue();
        assertThat(summary.latest()).isEmpty();
    }

    @Test
    @DisplayName("Cuenta aparte los que agotaron sus intentos y los que esperan al siguiente, y los detalla")
    void theOnesGivenUpAndTheOnesWaitingAreCountedApart() {
        events.waiting("MoneyWithdrawn", WHEN.plusSeconds(60));
        events.givenUp("MoneyDeposited");

        FailedEventsSummary summary = service.failedEvents(ADMIN);

        assertThat(summary.none()).isFalse();
        assertThat(summary.failed()).isEqualTo(1);
        assertThat(summary.retrying()).isEqualTo(1);
        assertThat(summary.latest()).containsExactly(
                new FailedEventSummary("MoneyDeposited", ACCOUNT, WHEN, Optional.empty()),
                new FailedEventSummary("MoneyWithdrawn", ACCOUNT, WHEN, Optional.of(WHEN.plusSeconds(60))));
    }

    @Test
    @DisplayName("Detalla como mucho los veinte más recientes, aunque cuente todos")
    void atMostTheTwentyLatestAreDetailed() {
        for (int event = 0; event < 25; event++) {
            events.givenUp("MoneyDeposited");
        }

        FailedEventsSummary summary = service.failedEvents(ADMIN);

        assertThat(summary.failed()).isEqualTo(25);
        assertThat(summary.latest()).hasSize(FailedEventsSummary.MAX_LATEST);
    }

    @Test
    @DisplayName("Reintentar devuelve cuántos vuelven a la cola y deja constancia de quién lo pidió")
    void retryingReturnsHowManyGoBackAndRecordsWhoAskedForIt(CapturedOutput output) {
        events.givenUp("MoneyDeposited");
        events.waiting("MoneyWithdrawn", WHEN);

        assertThat(service.retryFailedEvents(ADMIN)).isEqualTo(2);

        assertThat(service.failedEvents(ADMIN).none()).isTrue();
        assertThat(output.getAll()).contains("Auditoría · eventos sin entregar · reintentados 2 · por admin");
    }

    @Test
    @DisplayName("Reintentar sin eventos sin entregar devuelve cero")
    void retryingWithNothingUndeliveredReturnsZero() {
        assertThat(service.retryFailedEvents(ADMIN)).isZero();
    }

    @Test
    @DisplayName("Un cliente no puede consultarlos ni reintentarlos")
    void aCustomerCanNeitherSeeNorRetryThem() {
        events.givenUp("MoneyDeposited");

        assertThatExceptionOfType(ForbiddenOperationException.class)
                .isThrownBy(() -> service.failedEvents(CUSTOMER))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.forbidden.failed-events"));
        assertThatExceptionOfType(ForbiddenOperationException.class)
                .isThrownBy(() -> service.retryFailedEvents(CUSTOMER))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.forbidden.failed-events"));
        assertThat(events.failed()).isEqualTo(1);
    }

    /** Doble en memoria del puerto de salida: del más nuevo al más antiguo, como el outbox. */
    private static final class InMemoryFailedEvents implements FailedEvents {

        private final List<FailedEvent> rows = new ArrayList<>();

        void givenUp(String type) {
            rows.addFirst(new Row(type, ACCOUNT, WHEN, Optional.empty()));
        }

        void waiting(String type, Instant nextAttemptAt) {
            rows.addFirst(new Row(type, ACCOUNT, WHEN, Optional.of(nextAttemptAt)));
        }

        @Override
        public long failed() {
            return rows.stream().filter(row -> row.nextAttemptAt().isEmpty()).count();
        }

        @Override
        public long retrying() {
            return rows.size() - failed();
        }

        @Override
        public List<FailedEvent> latest(int limit) {
            return rows.stream().limit(limit).toList();
        }

        @Override
        public int putBack() {
            int found = rows.size();
            rows.clear();
            return found;
        }
    }

    private record Row(String type, UUID accountId, Instant occurredOn, Optional<Instant> nextAttemptAt)
            implements FailedEvent {
    }
}
