package com.dawnrock.ddd.adapter.in.rest;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dawnrock.ddd.adapter.in.CurrentCaller;
import com.dawnrock.ddd.application.GeneralLedgerQueries;

import lombok.RequiredArgsConstructor;

/**
 * API REST del libro mayor (#259): {@code GET /api/bank/general-ledger}, los totales por divisa y el total del libro. Solo
 * para el administrador, su gestor (R41): {@link ApiSecurityConfig} lo exige y el servicio lo vuelve a comprobar. Delega
 * en el puerto de entrada {@link GeneralLedgerQueries}. Contrato: {@code docs/contracts/general-ledger.md}.
 */
@RestController
@RequestMapping("/api/bank")
@RequiredArgsConstructor
public class GeneralLedgerController {

    private final GeneralLedgerQueries ledger;

    @GetMapping("/general-ledger")
    public GeneralLedgerResponse generalLedger(Authentication authentication) {
        return GeneralLedgerResponse.from(ledger.summary(CurrentCaller.from(authentication)));
    }
}
