package com.dawnrock.ddd.adapter.out.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

import com.dawnrock.ddd.application.DeliveryAlerts;
import com.dawnrock.ddd.domain.model.DomainEvent;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.domain.model.MoneyDeposited;
import com.dawnrock.ddd.domain.model.MoneyWithdrawn;
import com.dawnrock.ddd.support.MutableClock;

@DisplayName("Relé del outbox")
class OutboxRelayTests {

    private static final Instant NOW = Instant.parse("2026-11-24T10:00:00Z");
    private static final MonetaryAmount AMOUNT = new MonetaryAmount(new BigDecimal("10.00"), Currency.getInstance("EUR"));
    /** Con las esperas por defecto: 10 s, 1 min, 5 min y 30 min. */
    private static final int MAX_ATTEMPTS = 5;
    private static final OutboxProperties PROPERTIES = new OutboxProperties(null, null, null, null);
    private static final Duration LONGEST_WAIT = Duration.ofMinutes(30);

    private final OutboxEventJpaRepository repository = OutboxTestDatabase.bean(OutboxEventJpaRepository.class);
    private final DomainEventTypes types = new DomainEventTypes();
    private final ApplicationEventPublisher spring = mock(ApplicationEventPublisher.class);
    private final DeliveryAlerts alerts = mock(DeliveryAlerts.class);
    private final MutableClock clock = new MutableClock(NOW);
    private final OutboxRelay relay = new OutboxRelay(repository, types, spring,
            PROPERTIES, clock, OutboxTestDatabase.bean(TransactionTemplate.class),
            new FailedEventAlerter(repository, alerts, PROPERTIES, clock));

    @BeforeEach
    void setUp() {
        OutboxTestDatabase.clear();
    }

    @Test
    @DisplayName("Entrega los eventos pendientes en orden y los marca como publicados")
    void deliversPendingEventsInOrderAndMarksThemPublished() {
        DomainEvent first = deposited();
        DomainEvent second = withdrawn();
        Long firstId = store(first);
        Long secondId = store(second);

        relay.relayPending();

        InOrder order = inOrder(spring);
        order.verify(spring).publishEvent(first);
        order.verify(spring).publishEvent(second);
        assertThat(row(firstId).publishedAt).isEqualTo(NOW);
        assertThat(row(secondId).publishedAt).isEqualTo(NOW);
    }

    @Test
    @DisplayName("Un evento ya publicado no se vuelve a entregar")
    void aPublishedEventIsNotDeliveredAgain() {
        store(deposited());
        relay.relayPending();

        relay.relayPending();

        verify(spring, times(1)).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("Si un consumidor falla, los demás eventos se entregan y el fallido se reintenta tras su espera")
    void whenAConsumerFailsTheOthersAreDeliveredAndTheFailedOneIsRetried() {
        DomainEvent failing = deposited();
        DomainEvent other = withdrawn();
        Long failingId = store(failing);
        Long otherId = store(other);
        willThrow(new IllegalStateException("el consumidor no está disponible")).given(spring).publishEvent(failing);

        relay.relayPending();

        OutboxEventEntity failed = row(failingId);
        assertThat(failed.publishedAt).isNull();
        assertThat(failed.attempts).isEqualTo(1);
        assertThat(failed.lastError).contains("el consumidor no está disponible");
        assertThat(row(otherId).publishedAt).isEqualTo(NOW);

        reset(spring);
        clock.advance(Duration.ofSeconds(9));
        relay.relayPending();
        verify(spring, never()).publishEvent(any(Object.class));

        clock.advance(Duration.ofSeconds(1));
        relay.relayPending();

        verify(spring).publishEvent(failing);
        assertThat(row(failingId).publishedAt).isEqualTo(NOW.plusSeconds(10));
    }

    @Test
    @DisplayName("Tras el máximo de intentos fallidos el evento se marca como fallido y no se vuelve a intentar")
    void afterTheMaximumFailedAttemptsTheEventIsMarkedFailedAndNotRetried() {
        DomainEvent failing = deposited();
        Long id = store(failing);
        willThrow(new IllegalStateException("siempre falla")).given(spring).publishEvent(failing);

        for (int attempt = 0; attempt < MAX_ATTEMPTS + 2; attempt++) {
            relay.relayPending();
            clock.advance(LONGEST_WAIT);
        }

        verify(spring, times(MAX_ATTEMPTS)).publishEvent(failing);
        OutboxEventEntity failed = row(id);
        assertThat(failed.attempts).isEqualTo(MAX_ATTEMPTS);
        assertThat(failed.failedAt).isEqualTo(NOW.plus(LONGEST_WAIT.multipliedBy(MAX_ATTEMPTS - 1L)));
        assertThat(failed.nextAttemptAt).as("ya no espera a ningún intento").isNull();
        assertThat(failed.publishedAt).isNull();
        verify(spring, never()).publishEvent(withdrawn());
    }

    @Test
    @DisplayName("Los cinco intentos se reparten en media hora: a los 0 s, 10 s, 1 min 10 s, 6 min 10 s y 36 min 10 s")
    void theFiveAttemptsAreSpreadOverHalfAnHour() {
        DomainEvent failing = deposited();
        store(failing);
        List<Duration> attempts = new ArrayList<>();
        willAnswer(invocation -> {
            attempts.add(Duration.between(NOW, clock.instant()));
            throw new IllegalStateException("siempre falla");
        }).given(spring).publishEvent(failing);

        for (int pass = 0; pass <= Duration.ofMinutes(45).toSeconds() / 10; pass++) {
            relay.relayPending();
            clock.advance(Duration.ofSeconds(10));
        }

        assertThat(attempts).containsExactly(Duration.ZERO, Duration.ofSeconds(10), Duration.ofSeconds(70),
                Duration.ofSeconds(370), Duration.ofSeconds(2170));
    }

    @Test
    @DisplayName("Mientras un evento espera a su siguiente intento, los que van detrás se entregan")
    void whileAnEventWaitsTheOnesBehindAreDelivered() {
        DomainEvent failing = deposited();
        store(failing);
        willThrow(new IllegalStateException("falla")).given(spring).publishEvent(failing);
        relay.relayPending();
        Long behindId = store(withdrawn());

        relay.relayPending();

        verify(spring, times(1)).publishEvent(failing);
        assertThat(row(behindId).publishedAt).isEqualTo(NOW);
    }

    @Test
    @DisplayName("Un consumidor que falla dentro de su propia transacción cuenta el intento y no bloquea los eventos siguientes")
    void aConsumerFailingInsideItsOwnTransactionCountsTheAttemptAndDoesNotBlockTheQueue() {
        DomainEvent failing = deposited();
        DomainEvent other = withdrawn();
        Long failingId = store(failing);
        Long otherId = store(other);
        TransactionTemplate consumerTransaction = OutboxTestDatabase.bean(TransactionTemplate.class);
        willAnswer(invocation -> {
            // Como un consumidor que llama a un caso de uso: su transacción se une a la del relé y la marca para deshacer
            consumerTransaction.executeWithoutResult(status -> {
                throw new IllegalStateException("el caso de uso del consumidor ha fallado");
            });
            return null;
        }).given(spring).publishEvent(failing);

        relay.relayPending();

        OutboxEventEntity failed = row(failingId);
        assertThat(failed.attempts).isEqualTo(1);
        assertThat(failed.lastError).contains("el caso de uso del consumidor ha fallado");
        assertThat(failed.publishedAt).isNull();
        assertThat(row(otherId).publishedAt).isEqualTo(NOW);
    }

    @Test
    @DisplayName("La limpieza borra los eventos publicados hace más de la retención y conserva los recientes, los pendientes y los fallidos")
    void theCleanUpDeletesOldPublishedEventsAndKeepsTheRest() {
        Long old = store(deposited());
        Long recent = store(withdrawn());
        Long pending = store(deposited());
        Long failed = store(withdrawn());
        OutboxTestDatabase.inTransaction(() -> {
            repository.findById(old).orElseThrow().markPublished(NOW.minus(Duration.ofDays(8)));
            repository.findById(recent).orElseThrow().markPublished(NOW.minus(Duration.ofDays(1)));
            repository.findById(failed).orElseThrow().recordFailedAttempt("falló", List.of(), NOW.minus(Duration.ofDays(30)));
            return null;
        });

        relay.cleanUp();

        assertThat(OutboxTestDatabase.inTransaction(() -> repository.findAll()))
                .extracting(row -> row.id)
                .containsExactlyInAnyOrder(recent, pending, failed);
    }

    @Test
    @DisplayName("Un evento que todavía tiene intentos no avisa; tres que los agotan en la misma pasada dan un solo aviso")
    void threeEventsGivenUpInTheSamePassGiveASingleAlert() {
        everythingFails();
        store(deposited());
        store(withdrawn());
        store(deposited());

        failedPasses(MAX_ATTEMPTS - 1);
        verify(alerts, never()).undelivered(anyLong());

        relay.relayPending();
        verify(alerts).undelivered(3);
    }

    @Test
    @DisplayName("Lo que se agota durante el silencio se avisa al terminar este, con el total")
    void whatIsGivenUpDuringTheSilenceIsAnnouncedWhenItEnds() {
        everythingFails();
        store(deposited());
        failedPasses(MAX_ATTEMPTS - 1);
        Long second = store(withdrawn());
        OutboxTestDatabase.inTransaction(() -> {
            repository.findById(second).orElseThrow().attempts = MAX_ATTEMPTS - 1;
            return null;
        });
        Long third = store(withdrawn());
        relay.relayPending();
        verify(alerts).undelivered(2);

        OutboxTestDatabase.inTransaction(() -> {
            OutboxEventEntity row = repository.findById(third).orElseThrow();
            row.attempts = MAX_ATTEMPTS - 1;
            row.nextAttemptAt = null;
            return null;
        });
        clock.advance(Duration.ofMinutes(9));
        relay.relayPending();
        verify(alerts, times(1)).undelivered(anyLong());

        clock.advance(Duration.ofMinutes(1));
        relay.relayPending();
        verify(alerts).undelivered(3);

        clock.advance(Duration.ofMinutes(30));
        relay.relayPending();
        verify(alerts, times(2)).undelivered(anyLong());
    }

    @Test
    @DisplayName("Si el aviso falla, los demás eventos de la pasada se entregan y la pasada siguiente también corre")
    void anAlertThatFailsDoesNotStopTheDelivery() {
        DomainEvent failing = deposited();
        store(failing);
        willThrow(new IllegalStateException("falla")).given(spring).publishEvent(failing);
        willThrow(new IllegalStateException("Telegram")).given(alerts).undelivered(anyLong());
        failedPasses(MAX_ATTEMPTS - 1);
        Long otherId = store(withdrawn());

        assertThatNoException().isThrownBy(relay::relayPending);

        verify(alerts).undelivered(1);
        assertThat(row(otherId).publishedAt).isNotNull();
    }

    private void everythingFails() {
        willThrow(new IllegalStateException("falla")).given(spring).publishEvent(any(Object.class));
    }

    private void failedPasses(int passes) {
        for (int pass = 0; pass < passes; pass++) {
            relay.relayPending();
            clock.advance(LONGEST_WAIT);
        }
    }

    private Long store(DomainEvent event) {
        return OutboxTestDatabase.inTransaction(() -> repository.save(new OutboxEventEntity(types.typeOf(event),
                event.accountId(), types.toJson(event), event.occurredOn(), NOW)).id);
    }

    private OutboxEventEntity row(Long id) {
        return OutboxTestDatabase.inTransaction(() -> repository.findById(id).orElseThrow());
    }

    private static MoneyDeposited deposited() {
        return new MoneyDeposited(UUID.fromString("11111111-2222-3333-4444-555555555555"),
                UUID.fromString("00000000-0000-0000-0000-000000000001"), AMOUNT, NOW);
    }

    private static MoneyWithdrawn withdrawn() {
        return new MoneyWithdrawn(UUID.fromString("11111111-2222-3333-4444-555555555555"),
                UUID.fromString("00000000-0000-0000-0000-000000000002"), AMOUNT, NOW);
    }
}
