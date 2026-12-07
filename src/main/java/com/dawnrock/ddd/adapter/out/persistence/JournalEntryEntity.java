package com.dawnrock.ddd.adapter.out.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

/**
 * Fila de un asiento del libro mayor (#259). No es el agregado: {@link JournalEntryMapper} traduce entre las dos. Las
 * líneas van en su propia tabla y en orden. La cuenta de cliente es nula, y el motivo y el autor están, en los asientos
 * manuales y las anulaciones (#260). Una revalorización (#261) no lleva cuenta, motivo ni autor, y lleva su divisa, su tipo y la fecha
 * del tipo. La fuente ({@code sourceKind}, {@code sourceId}) es única en la base.
 */
@Entity
@Table(name = "journal_entry")
class JournalEntryEntity {

    @Id
    UUID id;
    String sourceKind;
    UUID sourceId;
    UUID accountId;
    Instant bookedAt;
    String reason;
    String postedBy;
    String revaluedCurrency;
    BigDecimal revaluationRate;
    LocalDate rateDate;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "journal_line", joinColumns = @JoinColumn(name = "entry_id"))
    @OrderColumn(name = "line_no")
    List<JournalLineEntity> lines = new ArrayList<>();

    protected JournalEntryEntity() {
    }

    JournalEntryEntity(UUID id) {
        this.id = id;
    }
}
