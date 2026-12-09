package com.dawnrock.ddd.adapter.in.web;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;

import lombok.Getter;
import lombok.Setter;

/**
 * Formulario de aceptar una cotización (#257): lleva la cotización y, solo para la web, el importe y la divisa que se
 * cotizaron, para que «Volver a cotizar» repita la petición sin que el usuario vuelva a escribirlos. El servicio solo
 * recibe la cotización: lo demás sale de ella.
 */
@Getter
@Setter
public class ConvertedDepositForm {

    @NotNull(message = "{quote.invalid}")
    private UUID quoteId;

    private BigDecimal amount;

    private String currency;

    /**
     * Si hay con qué repetir la cotización (una petición manipulada puede no traerlo).
     *
     * @return {@code true} si el importe y una divisa de tres letras están presentes
     */
    public boolean canRequote() {
        return amount != null && currency != null && currency.matches("[A-Z]{3}");
    }
}
