package com.dawnrock.ddd.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.List;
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
}
