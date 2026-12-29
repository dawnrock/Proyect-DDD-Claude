package com.dawnrock.ddd.adapter.in;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Aplica el límite por operación de dinero a la petición en curso (#309, ADR 0037): resuelve la IP del cliente y
 * delega en {@link OperationRateLimitCheck}. Lo usan los adaptadores de entrada (REST y web) para no acoplarse a la vez
 * al límite y al resolutor de IP; recibe la petición HTTP como proxy del ámbito de petición, así que el adaptador solo
 * le pasa el usuario. Lo crea {@link OperationRateLimitSupport}.
 */
public class OperationRateLimitGuard {

    private final OperationRateLimitCheck limit;
    private final ClientIpResolver clientIps;
    private final HttpServletRequest request;

    /**
     * Crea el guardián sobre el límite, el resolutor de IP y la petición HTTP en curso.
     *
     * @param limit     la comprobación del límite por operación
     * @param clientIps el resolutor de la IP del cliente
     * @param request   la petición HTTP en curso (proxy del ámbito de petición)
     */
    public OperationRateLimitGuard(OperationRateLimitCheck limit, ClientIpResolver clientIps, HttpServletRequest request) {
        this.limit = limit;
        this.clientIps = clientIps;
        this.request = request;
    }

    /**
     * Cuenta la operación del usuario desde la IP de la petición en curso y la rechaza si algún límite está lleno.
     *
     * @param username el usuario que hace la operación
     * @throws TooManyOperationsException si algún límite (usuario, IP o total) está lleno
     */
    public void check(String username) {
        limit.check(clientIps.resolve(request), username);
    }
}
