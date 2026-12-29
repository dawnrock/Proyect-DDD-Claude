package com.dawnrock.ddd.adapter.in.rest;

import java.net.URI;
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

import com.dawnrock.ddd.application.AccountDetails;
import com.dawnrock.ddd.application.AccountSummary;
import com.dawnrock.ddd.application.AccountOpeningCommands;
import com.dawnrock.ddd.application.CheckingAccountQueries;
import com.dawnrock.ddd.application.MoneyMovementCommands;
import com.dawnrock.ddd.application.DepositCommand;
import com.dawnrock.ddd.application.OpenAccountCommand;
import com.dawnrock.ddd.application.TransactionSummary;
import com.dawnrock.ddd.application.WithdrawCommand;
import com.dawnrock.ddd.adapter.in.CurrentCaller;
import com.dawnrock.ddd.adapter.in.OperationRateLimitGuard;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * API REST de cuentas: {@code /api/accounts}. Mapea la petición a un command, delega en los puertos de entrada
 * {@link AccountOpeningCommands}, {@link MoneyMovementCommands} y {@link CheckingAccountQueries} y convierte las vistas
 * de aplicación en DTOs de respuesta. Los errores los traduce {@link RestExceptionHandler}. Contrato: {@code docs/contracts/open-query-list-accounts.md}.
 */
@RestController
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountOpeningCommands commands;

    private final MoneyMovementCommands movements;

    private final CheckingAccountQueries queries;

    private final OperationRateLimitGuard rateLimit;

    /**
     * Abre una cuenta corriente con su depósito inicial. Responde 201 con la cuenta y su URL en la cabecera
     * {@code Location}.
     *
     * @param authentication usuario que pide la apertura
     * @param request        datos del titular, el depósito inicial y la divisa de la cuenta
     * @return la cuenta abierta
     */
    @PostMapping
    public ResponseEntity<AccountSummaryResponse> openAccount(
            Authentication authentication, @Valid @RequestBody OpenAccountRequest request) {
        rateLimit.check(authentication.getName());
        // Los campos del titular que falten quedan vacíos y la divisa que falte es EUR: lo hace el command
        OpenAccountCommand command = new OpenAccountCommand(request.holderName(), request.holderTaxId(),
                request.holderEmail(), request.initialDeposit(), request.ownerUsername(), request.currency());

        AccountSummaryResponse body = toResponse(commands.openAccount(CurrentCaller.from(authentication), command));
        return ResponseEntity.created(URI.create("/api/accounts/" + body.id())).body(body);
    }

    /**
     * Sustituye el IBAN de la cuenta por otro que genera el banco. Solo administradores (R32).
     *
     * @param authentication usuario que pide el cambio
     * @param id             cuenta a la que se cambia el IBAN
     * @return la cuenta con su nuevo IBAN
     */
    @PostMapping("/{id}/account-number")
    public AccountSummaryResponse regenerateAccountNumber(Authentication authentication, @PathVariable UUID id) {
        return toResponse(commands.regenerateAccountNumber(CurrentCaller.from(authentication), id));
    }

    /**
     * Lista las cuentas que puede ver quien pide la petición.
     *
     * @param authentication usuario que pide la lista
     * @return resúmenes de las cuentas visibles para ese usuario
     */
    @GetMapping
    public List<AccountSummaryResponse> listAccounts(Authentication authentication) {
        return queries.listAccounts(CurrentCaller.from(authentication)).stream().map(AccountController::toResponse).toList();
    }

    /**
     * Devuelve el detalle de una cuenta, con su titular y sus movimientos.
     *
     * @param authentication usuario que pide la cuenta
     * @param id             identificador de la cuenta
     * @return el detalle de la cuenta
     */
    @GetMapping("/{id}")
    public AccountDetailsResponse findAccount(Authentication authentication, @PathVariable UUID id) {
        return toResponse(queries.findAccount(CurrentCaller.from(authentication), id));
    }

    /**
     * Ingresa un importe en la cuenta. Sin divisa en la petición, el ingreso es en EUR. Responde 201 con el movimiento.
     *
     * @param authentication usuario que hace el ingreso
     * @param id             cuenta a la que se ingresa
     * @param request        importe y divisa del ingreso
     * @return el movimiento de ingreso creado
     */
    @PostMapping("/{id}/deposits")
    public ResponseEntity<TransactionResponse> deposit(
            Authentication authentication, @PathVariable UUID id, @Valid @RequestBody MovementRequest request) {
        rateLimit.check(authentication.getName());
        // Sin divisa en la petición, el command usa EUR
        DepositCommand command = new DepositCommand(id, request.amount(), request.currency());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(toResponse(movements.deposit(CurrentCaller.from(authentication), command)));
    }

    /**
     * Retira un importe de la cuenta. Sin divisa en la petición, la retirada es en EUR. Si el saldo no lo permite, el
     * movimiento queda rechazado y el saldo no cambia.
     *
     * @param authentication usuario que hace la retirada
     * @param id             cuenta de la que se retira
     * @param request        importe y divisa de la retirada
     * @return el movimiento de retirada, aprobado o rechazado
     */
    @PostMapping("/{id}/withdrawals")
    public ResponseEntity<TransactionResponse> withdraw(
            Authentication authentication, @PathVariable UUID id, @Valid @RequestBody MovementRequest request) {
        rateLimit.check(authentication.getName());
        // Sin divisa en la petición, el command usa EUR
        WithdrawCommand command = new WithdrawCommand(id, request.amount(), request.currency());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(toResponse(movements.withdraw(CurrentCaller.from(authentication), command)));
    }

    static AccountSummaryResponse toResponse(AccountSummary summary) {
        return new AccountSummaryResponse(summary.id(), summary.accountNumber(), summary.holderName(),
                summary.segment(), summary.balance(), summary.currency());
    }

    private static AccountDetailsResponse toResponse(AccountDetails details) {
        return new AccountDetailsResponse(details.id(), details.accountNumber(), details.holderName(),
                details.holderTaxId(), details.holderEmail(), details.segment(), details.balance(), details.currency(),
                details.transactions().stream().map(AccountController::toResponse).toList());
    }

    static TransactionResponse toResponse(TransactionSummary transaction) {
        return new TransactionResponse(transaction.id(), transaction.type(), transaction.amount(),
                transaction.currency(), transaction.occurredOn(), transaction.status(),
                transaction.counterpartAccountNumber().orElse(null),
                transaction.conversion()
                        .map(conversion -> new ConversionResponse(conversion.originalAmount(),
                                conversion.originalCurrency(), conversion.appliedRate()))
                        .orElse(null));
    }
}
