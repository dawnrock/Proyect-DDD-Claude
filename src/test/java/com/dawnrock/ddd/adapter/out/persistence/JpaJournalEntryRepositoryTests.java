package com.dawnrock.ddd.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalEntryRepositoryContract;
import com.dawnrock.ddd.domain.model.JournalSource;

class JpaJournalEntryRepositoryTests extends JournalEntryRepositoryContract {

    private JournalEntryRepository adapter;

    /** El adaptador sobre la base del test, con cada llamada en su propia transacción. */
    @Override
    protected JournalEntryRepository createRepository() {
        JpaTestDatabase.clear();
        adapter = new JpaJournalEntryRepository(JpaTestDatabase.bean(JournalEntryJpaRepository.class));
        return new JournalEntryRepository() {
            @Override
            public JournalEntry save(JournalEntry entry) {
                return JpaTestDatabase.inTransaction(() -> adapter.save(entry));
            }

            @Override
            public boolean existsFor(JournalSource source) {
                return JpaTestDatabase.inTransaction(() -> adapter.existsFor(source));
            }

            @Override
            public Optional<JournalEntry> findById(UUID id) {
                return JpaTestDatabase.inTransaction(() -> adapter.findById(id));
            }

            @Override
            public List<JournalEntry> findAll() {
                return JpaTestDatabase.inTransaction(() -> adapter.findAll());
            }
        };
    }

    @Test
    @DisplayName("Un segundo asiento del mismo suceso lo rechaza el índice único de la fuente")
    void aSecondEntryOfTheSameSourceIsRejectedByTheUniqueIndex() {
        JournalEntry first = aDeposit("10.00", NOW);
        repository.save(first);
        JournalEntry second = JournalEntry.reconstitute(UUID.randomUUID(), first.source(), first.customerAccount(), NOW,
                first.lines(), first.reason(), first.postedBy());

        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> repository.save(second));
        assertThat(repository.findAll()).containsExactly(first);
    }

    @Test
    @DisplayName("Las líneas con importe en divisa guardan los dos a la vez o ninguno: lo exige la base")
    void theDatabaseRequiresTheForeignAmountAndCurrencyTogether() {
        repository.save(aDeposit("10.00", NOW));
        JdbcTemplate jdbc = JpaTestDatabase.bean(JdbcTemplate.class);

        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(
                () -> jdbc.update("update journal_line set foreign_amount = 1.0000"));
    }

    @Test
    @DisplayName("Un asiento guardado con una cuenta contable desconocida no se carga: lo guardado no es coherente")
    void aStoredEntryWithAnUnknownLedgerAccountIsNotLoaded() {
        repository.save(aDeposit("10.00", NOW));
        JpaTestDatabase.bean(JdbcTemplate.class)
                .update("update journal_line set ledger_account = 'PETTY_CASH' where ledger_account = 'CASH'");

        assertThatIllegalStateException().isThrownBy(() -> repository.findAll());
    }

    @Test
    @DisplayName("La base exige motivo y autor en los asientos manuales y las anulaciones, y no en los automáticos")
    void theDatabaseRequiresReasonAndAuthorExactlyOnManualEntriesAndReversals() {
        JournalEntry manual = aManualEntry(NOW);
        repository.save(manual);
        repository.save(aDeposit("10.00", NOW));
        JdbcTemplate jdbc = JpaTestDatabase.bean(JdbcTemplate.class);

        assertThatExceptionOfType(DataIntegrityViolationException.class)
                .isThrownBy(() -> jdbc.update("update journal_entry set reason = null where source_kind = 'MANUAL'"));
        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(
                () -> jdbc.update("update journal_entry set posted_by = null where source_kind = 'MANUAL'"));
        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(
                () -> jdbc.update("update journal_entry set reason = 'x', posted_by = 'x' where source_kind = 'DEPOSIT'"));
        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(
                () -> jdbc.update("update journal_entry set account_id = null where source_kind = 'DEPOSIT'"));
        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> jdbc.update(
                "update journal_entry set account_id = random_uuid() where source_kind = 'MANUAL'"));
    }

    @Test
    @DisplayName("Un asiento automático sigue rechazando la fuente repetida con la excepción de la base, no con la de anulación")
    void aRepeatedAutomaticSourceStillFailsWithTheDatabaseException() {
        JournalEntry manual = aManualEntry(NOW);
        repository.save(manual);
        repository.save(manual.reverse("Primera", "admin", NOW));
        JdbcTemplate jdbc = JpaTestDatabase.bean(JdbcTemplate.class);

        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> jdbc.update(
                "insert into journal_entry (id, source_kind, source_id, booked_at, reason, posted_by)"
                        + " select random_uuid(), source_kind, source_id, booked_at, reason, posted_by"
                        + " from journal_entry where source_kind = 'REVERSAL'"));
    }

    @Test
    @DisplayName("Una anulación que la base rechaza por otra restricción no se presenta como ya anulada")
    void aReversalRejectedForAnotherReasonIsNotReportedAsAlreadyReversed() {
        JournalEntry manual = aManualEntry(NOW);
        repository.save(manual);
        JournalEntry tooLongAuthor = manual.reverse("Primera", "a".repeat(101), NOW);

        assertThatExceptionOfType(DataIntegrityViolationException.class)
                .isThrownBy(() -> repository.save(tooLongAuthor));
    }

    @Test
    @DisplayName("La base exige la divisa, el tipo y la fecha en las revalorizaciones y en ningún otro asiento")
    void theDatabaseRequiresTheRevaluationExactlyOnRevaluations() {
        repository.save(aRevaluation("1.19", LocalDate.of(2026, 12, 7)));
        repository.save(aDeposit("10.00", NOW));
        JdbcTemplate jdbc = JpaTestDatabase.bean(JdbcTemplate.class);

        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> jdbc.update(
                "update journal_entry set revaluation_rate = null where source_kind = 'REVALUATION'"));
        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(
                () -> jdbc.update("update journal_entry set rate_date = null where source_kind = 'REVALUATION'"));
        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> jdbc.update(
                "update journal_entry set revalued_currency = null where source_kind = 'REVALUATION'"));
        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> jdbc.update(
                "update journal_entry set revalued_currency = 'GBP', revaluation_rate = 1.1, rate_date = current_date"
                        + " where source_kind = 'DEPOSIT'"));
        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> jdbc.update(
                "update journal_entry set account_id = random_uuid() where source_kind = 'REVALUATION'"));
        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> jdbc.update(
                "update journal_entry set reason = 'x', posted_by = 'x' where source_kind = 'REVALUATION'"));
    }

    @Test
    @DisplayName("Una revalorización que la base rechaza por otra restricción no se presenta como ya revalorizada")
    void aRevaluationRejectedForAnotherReasonIsNotReportedAsAlreadyRevalued() {
        // Un tipo con más de 12 cifras enteras no cabe en numeric(24, 12): otra restricción, no la de la fuente
        JournalEntry outOfRange = aRevaluation("10000000000000", LocalDate.of(2026, 12, 7));

        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> repository.save(outOfRange));
    }
}
