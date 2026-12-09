package com.dawnrock.ddd.application;

/**
 * No existe ninguna cuenta con el número de destino de una transferencia. La API lo traduce a 404, como cualquier
 * {@link NotFoundException}; la web lo muestra en el formulario de transferencia en lugar de la página 404, porque es
 * un dato que el usuario ha escrito (a diferencia de la cuenta de origen, que es la página en la que está).
 */
public class TargetAccountNotFoundException extends NotFoundException {

    /**
     * Crea el error para un número de cuenta de destino que no existe.
     *
     * @param accountNumber número de cuenta de destino que no existe
     */
    public TargetAccountNotFoundException(String accountNumber) {
        super("error.target-account.not-found", "No existe ninguna cuenta con el número {0}", accountNumber);
    }
}
