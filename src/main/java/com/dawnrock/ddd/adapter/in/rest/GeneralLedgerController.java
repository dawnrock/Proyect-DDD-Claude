package com.dawnrock.ddd.adapter.in.rest;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dawnrock.ddd.adapter.in.CurrentCaller;
import com.dawnrock.ddd.application.GeneralLedgerCommands;
import com.dawnrock.ddd.application.GeneralLedgerQueries;
import com.dawnrock.ddd.application.ReverseEntryCommand;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * API REST del libro mayor: {@code GET /api/bank/general-ledger}, los totales por divisa y el total del libro (#259), y
 * los asientos manuales (#260): {@code GET} y {@code POST /api/bank/general-ledger/entries} y
 * {@code POST /api/bank/general-ledger/entries/{entryId}/reversal}. Solo para el administrador, su gestor (R41):
 * {@link ApiSecurityConfig} lo exige y el servicio lo vuelve a comprobar. Delega en los puertos de entrada
 * {@link GeneralLedgerQueries} y {@link GeneralLedgerCommands}. Un asiento no se puede leer solo (no hay
 * {@code GET} de uno), así que los 201 no llevan {@code Location}. Contratos: {@code docs/contracts/general-ledger.md}
 * y {@code docs/contracts/manual-journal-entries.md}.
 */
@RestController
@RequestMapping("/api/bank")
@RequiredArgsConstructor
public class GeneralLedgerController {

    private final GeneralLedgerQueries ledger;
    private final GeneralLedgerCommands entries;

    @GetMapping("/general-ledger")
    public GeneralLedgerResponse generalLedger(Authentication authentication) {
        return GeneralLedgerResponse.from(ledger.summary(CurrentCaller.from(authentication)));
    }

    @GetMapping("/general-ledger/entries")
    public List<ManualEntryResponse> manualEntries(Authentication authentication) {
        return ledger.manualEntries(CurrentCaller.from(authentication)).stream().map(ManualEntryResponse::from).toList();
    }

    @PostMapping("/general-ledger/entries")
    public ResponseEntity<ManualEntryResponse> post(Authentication authentication,
                                                    @Valid @RequestBody ManualEntryRequest request) {
        // El formato que Bean Validation no ve (un importe en divisa sin divisa, una divisa inexistente) lo rechaza el command
        return ResponseEntity.status(HttpStatus.CREATED).body(ManualEntryResponse.from(
                entries.post(CurrentCaller.from(authentication), request.toCommand())));
    }

    @PostMapping("/general-ledger/entries/{entryId}/reversal")
    public ResponseEntity<ManualEntryResponse> reverse(Authentication authentication, @PathVariable UUID entryId,
                                                       @Valid @RequestBody ReversalRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ManualEntryResponse.from(
                entries.reverse(CurrentCaller.from(authentication), new ReverseEntryCommand(entryId, request.reason()))));
    }
}
