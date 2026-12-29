package com.dawnrock.ddd.adapter.in;

/**
 * Los tipos de evento de seguridad que se registran en el logger {@code security} (#232, ADR 0031). Sus nombres son el
 * valor de {@code event=} y forman parte del formato: no se renombran.
 */
public enum SecurityEvent {

    /** Un fallo de inicio de sesión inicia el bloqueo de un usuario o de una IP (ADR 0017). */
    LOGIN_LOCKED,
    /** Un alta rechazada por el límite de altas (ADR 0018). */
    SIGN_UP_REJECTED,
    /** Un alta fallida que revela un usuario o documento existentes llena el límite de sondeo (#139). */
    SIGN_UP_PROBING_LOCKED,
    /** Falla el retorno del inicio de sesión con Auth0 (no una identidad sin vincular). */
    AUTH0_LOGIN_FAILED,
    /** Falla el vínculo de una identidad de Auth0 con un usuario local. */
    IDENTITY_LINK_FAILED,
    /** La API rechaza un token no válido o de una identidad sin vincular (401). */
    API_TOKEN_REJECTED,
    /** La API rechaza una operación reservada por falta de rol (403 de la cadena de seguridad). */
    API_ACCESS_DENIED,
    /** Una operación reservada llega al caso de uso y se rechaza ({@code ForbiddenOperationException}). */
    OPERATION_FORBIDDEN,
    /** Una operación de dinero se rechaza por el límite por operación, por usuario o por IP (ADR 0037). */
    OPERATION_RATE_LIMITED
}
