package com.dawnrock.ddd.adapter.out.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

import com.dawnrock.ddd.application.DeliveryAlerts;
import com.dawnrock.ddd.application.FailedEvent;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.domain.model.MoneyDeposited;
import com.dawnrock.ddd.support.MutableClock;

@DisplayName("Eventos sin entregar del outbox")
class OutboxFailedEventsTests {

    private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");
    /** Una sola espera, de cinco minutos: dos intentos. */
    private static final OutboxProperties PROPERTIES =
            new OutboxProperties(null, List.of(Duration.ofMinutes(5)), null, null);

    private final OutboxEventJpaRepository repository = OutboxTestDatabase.bean(OutboxEventJpaRepository.class);
    private final DomainEventTypes types = new DomainEventTypes();
    private final OutboxFailedEvents failedEvents = new OutboxFailedEvents(repository);
    private final ApplicationEventPublisher spring = mock(ApplicationEventPublisher.class);
    private final MutableClock clock = new MutableClock(NOW);
    private final OutboxRelay relay = new OutboxRelay(repository, types, spring,
            PROPERTIES, clock, OutboxTestDatabase.bean(TransactionTemplate.class),
            new FailedEventAlerter(repository, mock(DeliveryAlerts.class), PROPERTIES, clock));

    @BeforeEach
    void setUp() {
        OutboxTestDatabase.clear();
    }

    @Test
    @DisplayName("Cuenta aparte los agotados y los que esperan, y no cuenta los recién guardados ni los entregados")
    void countsTheOnesGivenUpAndTheOnesWaitingAndNothingElse() {
        oneEventInEachState();

        assertThat(inTransaction(failedEvents::failed)).isEqualTo(1);
        assertThat(inTransaction(failedEvents::retrying)).isEqualTo(1);
    }

    @Test
    @DisplayName("Los más recientes salen del más nuevo al más antiguo, con su siguiente intento o sin él, hasta el límite")
    void theLatestComeNewestFirstUpToTheLimit() {
        oneEventInEachState();

        List<FailedEvent> latest = inTransaction(() -> failedEvents.latest(10));

        assertThat(latest).extracting(FailedEvent::accountId).containsExactly(account(2), account(1));
        assertThat(latest).extracting(FailedEvent::nextAttemptAt)
                .containsExactly(Optional.of(NOW.plus(Duration.ofMinutes(10))), Optional.empty());
        assertThat(latest.getFirst().type()).isEqualTo("MoneyDeposited");
        assertThat(latest.getFirst().occurredOn()).isEqualTo(NOW);
        assertThat(inTransaction(() -> failedEvents.latest(1))).hasSize(1);
    }

    @Test
    @DisplayName("Al volver a la cola, el agotado y el que espera se entregan en la pasada siguiente, y los demás no cambian")
    void requeuedEventsAreDeliveredOnTheNextPassAndTheRestDoNotChange() {
        oneEventInEachState();
        reset(spring);

        int requeued = inTransaction(failedEvents::requeue);
        relay.relayPending();

        assertThat(requeued).isEqualTo(2);
        verify(spring).publishEvent(deposited(1));
        verify(spring).publishEvent(deposited(2));
        verify(spring).publishEvent(deposited(4));
        verifyNoMoreInteractions(spring);
        assertThat(inTransaction(failedEvents::failed)).isZero();
        assertThat(inTransaction(failedEvents::retrying)).isZero();
    }

    @Test
    @DisplayName("Un evento que vuelve a la cola tiene otra vez todos sus intentos y conserva el último error")
    void aRequeuedEventHasAllItsAttemptsAgainAndKeepsTheLastError() {
        oneEventInEachState();

        inTransaction(failedEvents::requeue);

        OutboxEventEntity row = inTransaction(() -> repository.findAll().stream()
                .filter(event -> event.accountId.equals(account(1))).findFirst().orElseThrow());
        assertThat(row.attempts).isZero();
        assertThat(row.lastError).contains("no disponible");
    }

    @Test
    @DisplayName("Un reintento que llega mientras se anota un fallo espera y no se pierde")
    void aRequeueThatArrivesWhileAFailureIsBeingRecordedIsNotLost() throws Exception {
        store(1);
        willThrow(new IllegalStateException("falla")).given(spring).publishEvent(deposited(1));
        relay.relayPending();
        clock.advance(Duration.ofMinutes(5));
        CompletableFuture<Integer> requeue = new CompletableFuture<>();
        willThrow(new RequeuedWhileRecorded(requeue)).given(spring).publishEvent(deposited(1));

        relay.relayPending();

        assertThat(requeue.get(5, TimeUnit.SECONDS)).isEqualTo(1);
        assertThat(inTransaction(failedEvents::failed)).isZero();
        assertThat(inTransaction(() -> repository.findAll().getFirst().attempts)).isZero();
    }

    /** El relé pide el texto del fallo con la fila ya leída: justo entonces llega el reintento desde otro hilo. */
    private final class RequeuedWhileRecorded extends IllegalStateException {

        private final transient CompletableFuture<Integer> requeue;
        private boolean asked;

        RequeuedWhileRecorded(CompletableFuture<Integer> requeue) {
            this.requeue = requeue;
        }

        @Override
        public String toString() {
            if (!asked) {
                asked = true;
                requeue.completeAsync(() -> inTransaction(failedEvents::requeue));
                try {
                    requeue.get(300, TimeUnit.MILLISECONDS);
                } catch (TimeoutException e) {
                    return "el reintento espera a que se anote el fallo";
                } catch (InterruptedException | ExecutionException e) {
                    throw new IllegalStateException(e);
                }
            }
            return "falla";
        }
    }

    /** Cuenta 1, agotado; 2, esperando; 3, entregado; 4, recién guardado. */
    private void oneEventInEachState() {
        willThrow(new IllegalStateException("no disponible")).given(spring).publishEvent(deposited(1));
        willThrow(new IllegalStateException("no disponible")).given(spring).publishEvent(deposited(2));
        store(1);
        relay.relayPending();
        clock.advance(Duration.ofMinutes(5));
        store(2);
        store(3);
        relay.relayPending();
        store(4);
    }

    private void store(int number) {
        MoneyDeposited event = deposited(number);
        inTransaction(() -> repository.save(new OutboxEventEntity(types.typeOf(event), event.accountId(),
                types.toJson(event), event.occurredOn(), NOW)));
    }

    private static <T> T inTransaction(Supplier<T> work) {
        return OutboxTestDatabase.inTransaction(work);
    }

    private static UUID account(int number) {
        return new UUID(0, number);
    }

    private static MoneyDeposited deposited(int number) {
        return new MoneyDeposited(account(number), new UUID(1, number),
                new MonetaryAmount(new BigDecimal("10.00"), Currency.getInstance("EUR")), NOW);
    }
}
