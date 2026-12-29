package com.dawnrock.ddd.adapter.in.rest;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dawnrock.ddd.adapter.in.CurrentCaller;
import com.dawnrock.ddd.adapter.in.OperationRateLimitGuard;
import com.dawnrock.ddd.application.ConvertedDepositCommand;
import com.dawnrock.ddd.application.CurrencyQuoteSummary;
import com.dawnrock.ddd.application.ForeignCurrencyDepositCommands;
import com.dawnrock.ddd.application.QuoteDepositCommand;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * API REST del ingreso en otra divisa (#257): cotizar con {@code POST /api/accounts/{id}/currency-quotes} e ingresar con
 * la cotización con {@code POST /api/accounts/{id}/converted-deposits}. Delega en el puerto de entrada {@link ForeignCurrencyDepositCommands}; los errores los traduce
 * {@link RestExceptionHandler}. Una cotización no se puede leer después (no hay {@code GET}), así que el 201 no lleva
 * {@code Location}. Contrato: {@code docs/contracts/foreign-currency-deposit.md}.
 */
@RestController
@RequestMapping("/api/accounts/{id}")
@RequiredArgsConstructor
public class CurrencyQuoteController {

    private final ForeignCurrencyDepositCommands foreignDeposits;

    private final OperationRateLimitGuard rateLimit;

    /**
     * Cotiza un importe en otra divisa para la cuenta, con el tipo de mercado y el margen del banco. La cotización caduca
     * y solo se puede canjear una vez.
     *
     * @param authentication usuario que pide la cotización
     * @param id             cuenta para la que se cotiza
     * @param request        importe y divisa que entrega el cliente
     * @return la cotización emitida
     */
    @PostMapping("/currency-quotes")
    public ResponseEntity<CurrencyQuoteResponse> quote(
            Authentication authentication, @PathVariable UUID id, @Valid @RequestBody QuoteRequest request) {
        // La divisa ISO 4217 inexistente la rechaza el command (400); que sea la de la cuenta, el dominio (422)
        QuoteDepositCommand command = new QuoteDepositCommand(id, request.amount(), request.currency());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(toResponse(foreignDeposits.quote(CurrentCaller.from(authentication), command)));
    }

    /**
     * Ingresa en la cuenta el importe de una cotización canjeada, en la divisa de la cuenta. Responde 201 con el
     * movimiento creado.
     *
     * @param authentication usuario que hace el ingreso
     * @param id             cuenta a la que se ingresa
     * @param request        cotización que se acepta
     * @return el movimiento de ingreso creado
     */
    @PostMapping("/converted-deposits")
    public ResponseEntity<TransactionResponse> deposit(
            Authentication authentication, @PathVariable UUID id, @Valid @RequestBody ConvertedDepositRequest request) {
        rateLimit.check(authentication.getName());
        ConvertedDepositCommand command = new ConvertedDepositCommand(id, request.quoteId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AccountController.toResponse(foreignDeposits.deposit(CurrentCaller.from(authentication), command)));
    }

    private static CurrencyQuoteResponse toResponse(CurrencyQuoteSummary quote) {
        return new CurrencyQuoteResponse(quote.id(), quote.accountId(), quote.originalAmount(),
                quote.originalCurrency(), quote.convertedAmount(), quote.accountCurrency(), quote.marketRate(),
                quote.margin(), quote.appliedRate(), quote.rateDate(), quote.quotedAt(), quote.expiresAt());
    }
}
