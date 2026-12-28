package com.dawnrock.ddd.adapter.in.rest.support;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dawnrock.ddd.application.AccountNotFoundException;
import com.dawnrock.ddd.application.NotFoundException;
import com.dawnrock.ddd.domain.model.DomainException;
import com.dawnrock.ddd.domain.model.InsufficientInitialDepositException;
import com.dawnrock.ddd.domain.model.InvalidValueException;
import com.dawnrock.ddd.domain.model.MonetaryAmount;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

/**
 * Controlador solo para tests: lanza cada tipo de error para comprobar su traducción a HTTP. Como la
 * presentación, solo trabaja con las excepciones del dominio (D4); los objetos de valor que usa son solo los datos que
 * pide una excepción real (#224).
 */
@RestController
@RequestMapping("/test/errors")
public class FailingTestController {

    public record SampleRequest(@NotBlank String holderName, @Positive int amount) {
    }

    public static class UnwritableResponse {
        public String getDetail() {
            throw new IllegalStateException("detalle interno que nadie debe ver");
        }
    }

    static class SampleBusinessRuleException extends DomainException {
        SampleBusinessRuleException() {
            // Sin clave en los ficheros de mensajes: el adaptador muestra el texto en español de la excepción
            super("test.business-rule", "Regla de prueba incumplida");
        }
    }

    static class SampleNotFoundException extends NotFoundException {
        SampleNotFoundException() {
            super("test.not-found", "No existe el recurso de prueba 42");
        }
    }

    @GetMapping("/business-rule")
    public void businessRule() {
        throw new SampleBusinessRuleException();
    }

    @GetMapping("/not-found")
    public void notFound() {
        throw new SampleNotFoundException();
    }

    @GetMapping("/forbidden")
    public void forbidden() {
        throw com.dawnrock.ddd.application.ForbiddenOperationException.openAccounts();
    }

    @GetMapping("/invalid-argument")
    public void invalidArgument() {
        throw new IllegalArgumentException("El argumento de prueba no es válido");
    }

    @GetMapping("/insufficient-deposit")
    public void insufficientDeposit() {
        throw new InsufficientInitialDepositException(MonetaryAmount.euros("10.00"), MonetaryAmount.euros("50.00"));
    }

    @GetMapping("/account-not-found")
    public void accountNotFound() {
        throw new AccountNotFoundException(UUID.fromString("11111111-2222-3333-4444-555555555555"));
    }

    @GetMapping("/invalid-value")
    public void invalidValue() {
        throw new InvalidValueException("validation.tax-id.format", "El documento debe ser un DNI o un NIE");
    }

    /** Una respuesta que Jackson no puede escribir: Spring la traduce él mismo a un 500 (#282). */
    @GetMapping("/unwritable")
    public UnwritableResponse unwritable() {
        return new UnwritableResponse();
    }

    @PostMapping("/validation")
    public void validation(@Valid @RequestBody SampleRequest request) {
    }
}
