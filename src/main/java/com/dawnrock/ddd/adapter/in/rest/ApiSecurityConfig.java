package com.dawnrock.ddd.adapter.in.rest;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.session.DisableEncodeUrlFilter;

import com.dawnrock.ddd.adapter.in.Auth0Properties;
import com.dawnrock.ddd.adapter.in.AuthProperties;
import com.dawnrock.ddd.adapter.in.ContentSecurityPolicies;

import com.nimbusds.jose.RemoteKeySourceException;

/**
 * Seguridad de la API REST ({@code /api/**}, ADR 0008 y 0015): tokens JWT con {@code Authorization: Bearer}, sin
 * sesión y sin CSRF. Va antes que la de la web. HTTP Basic ya no se acepta (#122).
 * Son públicos {@code POST /api/auth/token} (pedir el token) y {@code POST /api/customers} (el alta de un cliente),
 * que solo existen con la autenticación local (#199);
 * {@code POST /api/accounts} (abrir una cuenta) y {@code POST /api/accounts/{id}/account-number} (sustituir su IBAN)
 * solo los permite a los administradores; la propiedad de cada cuenta la comprueba la capa de aplicación. El claim
 * {@code roles} del token se convierte en las autoridades {@code ROLE_*} y {@code sub} en el nombre, que
 * {@code CurrentCaller} traduce al {@code Caller}. Sin token, o con uno no válido o caducado, responde 401; sin el rol,
 * 403; ambos como {@code ProblemDetail} (RFC 9457) igual que {@link RestExceptionHandler}. Contrato:
 * {@code docs/contracts/login-roles.md}.
 *
 * <p>Dos emisores (#197, ADR 0024): cada token va al gestor de su {@code iss}. Los propios ({@code app.jwt.issuer},
 * HS256), solo con la autenticación local ({@code app.auth.local}), y, si está configurado
 * ({@link Auth0ApiTokensConfig}), los de acceso de Auth0 (RS256, con la audiencia de la API), cuyo {@code sub} se
 * traduce al usuario local con {@link Auth0AccessTokens}. Un emisor desconocido es un token no válido. Una identidad
 * de Auth0 sin vincular recibe 401; si no se pueden leer las claves de Auth0, 503. Las respuestas de error, en el
 * idioma de la petición, las escribe {@link ApiErrorResponses}.
 */
@Import({JwtSupport.class, ApiErrorResponses.class})
@Configuration
public class ApiSecurityConfig {

    /**
     * Cadena de filtros de la API ({@code /api/**}): tokens JWT sin sesión y sin CSRF, con un gestor de autenticación
     * por cada emisor de confianza y las reglas de acceso de cada ruta.
     *
     * @param http            constructor de la seguridad HTTP de Spring
     * @param ownDecoder      decodificador de los tokens propios (emisor local)
     * @param jwtProperties   emisor y duración de los tokens propios
     * @param authProperties  ajustes de autenticación; con la local activa se confía en los tokens propios
     * @param auth0Properties dominio y audiencia de Auth0
     * @param auth0Decoder    decodificador de los tokens de Auth0, si está configurado
     * @param auth0Tokens     convierte los tokens de Auth0 en usuario local, si está configurado
     * @param errors          escribe las respuestas de error 401, 403, 500 y 503 de la API
     * @return la cadena de filtros de la API, que se aplica antes que la de la web
     * @throws Exception si no se puede construir la cadena de seguridad
     */
    @Bean
    @Order(1)
    public SecurityFilterChain apiSecurity(HttpSecurity http, @Qualifier("jwtDecoder") JwtDecoder ownDecoder,
                                           JwtProperties jwtProperties, AuthProperties authProperties,
                                           Auth0Properties auth0Properties,
                                           @Qualifier(Auth0ApiTokensConfig.DECODER)
                                           ObjectProvider<JwtDecoder> auth0Decoder,
                                           ObjectProvider<Auth0AccessTokens> auth0Tokens,
                                           ApiErrorResponses errors) throws Exception {
        Map<String, AuthenticationManager> managers = new HashMap<>();
        if (authProperties.local()) {
            // Sin autenticación local (#199 en prod) los tokens propios no se emiten ni se aceptan
            trust(managers, jwtProperties.issuer(), manager(ownDecoder, jwtAuthenticationConverter()));
        }
        JwtDecoder auth0 = auth0Decoder.getIfAvailable();
        if (auth0 != null) {
            trust(managers, auth0Properties.issuerUri(),
                    manager(reachable(auth0), auth0Tokens.getObject()));
        }
        // 401, 403 y 503 en el idioma de la petición y con su código (#224), y sus eventos de seguridad (#232):
        // los escribe ApiErrorResponses
        return http
                .securityMatcher("/api/**")
                // El primero de la cadena (#282): un fallo imprevisto, aquí o en un controlador, da nuestro 500
                .addFilterBefore(errors.unexpectedErrors(), DisableEncodeUrlFilter.class)
                .authorizeHttpRequests(requests -> requests
                        // Públicas con cualquier método: uno no declarado llega a Spring MVC y responde 405, no 401
                        .requestMatchers("/api/auth/token", "/api/customers").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/accounts").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/accounts/*/account-number").hasRole("ADMIN")
                        .requestMatchers("/api/bank/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .authenticationManagerResolver(new JwtIssuerAuthenticationManagerResolver(managers::get))
                        .authenticationEntryPoint(errors)
                        .accessDeniedHandler(errors))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(errors)
                        .accessDeniedHandler(errors))
                .csrf(csrf -> csrf.disable())
                // Cabeceras de seguridad (#206, ADR 0025): la API solo devuelve JSON, así que su CSP no permite nada
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(ContentSecurityPolicies.api()))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy",
                                ContentSecurityPolicies.PERMISSIONS_POLICY)))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .build();
    }

    /**
     * Responde a las peticiones que rechaza el cortafuegos de Spring Security antes de llegar a ninguna cadena (#282). Es
     * único para toda la aplicación: solo cambia la respuesta de la API.
     *
     * @param errors escribe las respuestas de error de la API
     * @return el manejador, con un 400 {@code ProblemDetail} en la API y la respuesta de Spring Security en la web
     */
    @Bean
    public RequestRejectedHandler requestRejectedHandler(ApiErrorResponses errors) {
        return errors.malformedRequests();
    }

    /**
     * Confía en un emisor con su gestor. Dos gestores para el mismo {@code iss} (por ejemplo, {@code app.jwt.issuer}
     * igual que el tenant de Auth0) sería decidir al azar cuál valida: es un error de configuración.
     *
     * @throws IllegalStateException si el emisor ya tenía gestor
     */
    static void trust(Map<String, AuthenticationManager> managers, String issuer, AuthenticationManager manager) {
        if (managers.putIfAbsent(issuer, manager) != null) {
            throw new IllegalStateException("Dos configuraciones de tokens usan el mismo emisor: " + issuer);
        }
    }

    /**
     * El decodificador de Auth0 con su fallo de red traducido: no poder descargar las claves del tenant (la
     * {@link RemoteKeySourceException} de Nimbus) es {@link Auth0UnavailableException} (503). Cualquier otro fallo
     * (token mal formado, mal firmado, caducado, de otra audiencia, o un error criptográfico) sigue siendo un token no
     * válido (401).
     */
    private static JwtDecoder reachable(JwtDecoder auth0) {
        return token -> {
            try {
                return auth0.decode(token);
            } catch (JwtException e) {
                if (e.getCause() instanceof RemoteKeySourceException) {
                    throw new Auth0UnavailableException(e);
                }
                throw e instanceof BadJwtException ? e : new BadJwtException(e.getMessage(), e);
            }
        };
    }

    /** El gestor de un emisor: su decodificador (firma y validación) y cómo convertir el token en usuario. */
    private static AuthenticationManager manager(JwtDecoder decoder,
                                                 Converter<Jwt, ? extends AbstractAuthenticationToken> converter) {
        JwtAuthenticationProvider provider = new JwtAuthenticationProvider(decoder);
        provider.setJwtAuthenticationConverter(converter);
        return new ProviderManager(provider);
    }

    /** Claim {@code roles} ({@code ADMIN}, {@code USER}) → autoridades {@code ROLE_*}; {@code sub} → nombre. */
    static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(AccessTokenIssuer.ROLES_CLAIM);
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }
}
