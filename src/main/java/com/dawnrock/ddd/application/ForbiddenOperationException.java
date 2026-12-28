package com.dawnrock.ddd.application;

/** Un usuario sin rol de administrador intenta una operación reservada (abrir cuentas). La presentación da 403. */
public final class ForbiddenOperationException extends OperationNotAllowedException {

    private ForbiddenOperationException(String code, String spanishText) {
        super(code, spanishText);
    }

    /**
     * Abrir cuentas a cualquier titular es solo de administradores.
     *
     * @return el error con el código de «abrir cuentas» y su texto en español
     */
    public static ForbiddenOperationException openAccounts() {
        return new ForbiddenOperationException("error.forbidden.open-accounts",
                "Solo un administrador puede abrir cuentas");
    }

    /**
     * Dar a una cuenta un IBAN nuevo es solo de administradores.
     *
     * @return el error con el código de «regenerar el número de cuenta» y su texto en español
     */
    public static ForbiddenOperationException regenerateAccountNumber() {
        return new ForbiddenOperationException("error.forbidden.regenerate-account-number",
                "Solo un administrador puede generar un nuevo número de cuenta");
    }

    /**
     * Consultar el libro mayor es solo del administrador, su gestor (R41).
     *
     * @return el error con el código de «consultar el libro mayor» y su texto en español
     */
    public static ForbiddenOperationException viewGeneralLedger() {
        return new ForbiddenOperationException("error.forbidden.general-ledger",
                "Solo un administrador puede consultar el libro mayor");
    }

    /**
     * Revalorizar la posición en divisa es solo del administrador, gestor del libro mayor (R41, #261).
     *
     * @return el error con el código de «revalorizar» y su texto en español
     */
    public static ForbiddenOperationException revalue() {
        return new ForbiddenOperationException("error.forbidden.revaluation",
                "Solo un administrador puede revalorizar la posición en divisa");
    }

    /**
     * Asentar y anular asientos manuales es solo del administrador, gestor del libro mayor (R41, R43).
     *
     * @return el error con el código de «asientos manuales» y su texto en español
     */
    public static ForbiddenOperationException postJournalEntries() {
        return new ForbiddenOperationException("error.forbidden.journal-entries",
                "Solo un administrador puede asentar o anular asientos manuales");
    }

    /**
     * Consultar y reintentar los eventos sin entregar es solo del administrador, gestor del libro mayor (R41, #298).
     *
     * @return el error con el código de «eventos sin entregar» y su texto en español
     */
    public static ForbiddenOperationException manageFailedEvents() {
        return new ForbiddenOperationException("error.forbidden.failed-events",
                "Solo un administrador puede consultar o reintentar los eventos sin entregar");
    }
}
