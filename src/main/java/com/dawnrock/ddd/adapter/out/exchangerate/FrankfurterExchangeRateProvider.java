package com.dawnrock.ddd.adapter.out.exchangerate;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Currency;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import com.dawnrock.ddd.domain.model.ExchangeRate;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Adaptador de salida real del puerto {@link ExchangeRateProvider}: los tipos de referencia del BCE por Frankfurter
 * (#257), con el {@link HttpClient} del JDK y el Jackson que ya trae Spring Boot: sin dependencias nuevas. Se elige con
 * {@code app.exchange-rates.provider=frankfurter}.
 *
 * <p>Consulta {@code GET {base-url}/latest?base=GBP&symbols=EUR} y lee {@code date} y {@code rates.EUR}. El BCE publica
 * un tipo por día laborable, así que la fecha del tipo puede ser anterior a hoy. No sigue redirecciones ni lleva
 * credenciales. Resultados:
 *
 * <ul>
 *   <li>200 con el tipo: el tipo. Con una divisa que no aparece en {@code rates}: vacío.</li>
 *   <li>404 o 422 (divisa desconocida): vacío.</li>
 *   <li>Tiempo de espera agotado (conexión o respuesta), error de red, 5xx o cualquier otro estado, o una respuesta que
 *       no se puede leer o con un tipo que no es positivo: {@link ExchangeRateUnavailableException}. Una respuesta
 *       manipulada no llega al dominio.</li>
 * </ul>
 *
 * Los mensajes de error solo llevan el estado HTTP o el tipo del fallo, nunca el cuerpo de la respuesta.
 */
@Component
@ConditionalOnProperty(name = "app.exchange-rates.provider", havingValue = "frankfurter")
@EnableConfigurationProperties(ExchangeRateProperties.class)
class FrankfurterExchangeRateProvider implements ExchangeRateProvider {

    private static final String TIMED_OUT = "tiempo de espera agotado";
    private static final int OK = 200;
    private static final int NOT_FOUND = 404;
    private static final int UNPROCESSABLE = 422;
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private final ExchangeRateProperties properties;
    private final HttpClient http;

    FrankfurterExchangeRateProvider(ExchangeRateProperties properties) {
        this.properties = properties;
        this.http = HttpClient.newBuilder().connectTimeout(properties.timeout()).build();
    }

    @Override
    public Optional<ExchangeRate> currentRate(Currency from, Currency to) {
        Objects.requireNonNull(from, "La divisa de origen es obligatoria");
        Objects.requireNonNull(to, "La divisa de destino es obligatoria");
        if (from.equals(to)) {
            return Optional.empty();
        }
        HttpResponse<String> response = fetch(from, to);
        int status = response.statusCode();
        if (status == NOT_FOUND || status == UNPROCESSABLE) {
            return Optional.empty();
        }
        if (status != OK) {
            throw new ExchangeRateUnavailableException("estado HTTP " + status, null);
        }
        return parse(from, to, response.body());
    }

    private HttpResponse<String> fetch(Currency from, Currency to) {
        CompletableFuture<HttpResponse<String>> pending =
                http.sendAsync(requestFor(from, to), HttpResponse.BodyHandlers.ofString());
        try {
            // El plazo vale para toda la consulta, el cuerpo incluido, no solo hasta recibir las cabeceras
            return pending.get(properties.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            pending.cancel(true);
            throw new ExchangeRateUnavailableException(TIMED_OUT, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ExchangeRateUnavailableException("consulta interrumpida", e);
        } catch (ExecutionException e) {
            throw failed(e.getCause() == null ? e : e.getCause());
        }
    }

    private HttpRequest requestFor(Currency from, Currency to) {
        String base = properties.baseUrl().toString();
        URI uri = URI.create((base.endsWith("/") ? base : base + "/") + "latest?base=" + from.getCurrencyCode()
                + "&symbols=" + to.getCurrencyCode());
        return HttpRequest.newBuilder(uri)
                .timeout(properties.timeout())
                .header("Accept", "application/json")
                .GET()
                .build();
    }

    private static ExchangeRateUnavailableException failed(Throwable cause) {
        String detail = cause instanceof HttpTimeoutException
                ? TIMED_OUT
                : "error de red (" + cause.getClass().getSimpleName() + ")";
        return new ExchangeRateUnavailableException(detail, cause);
    }

    private static Optional<ExchangeRate> parse(Currency from, Currency to, String body) {
        try {
            JsonNode root = JSON.readTree(body);
            JsonNode rates = root.path("rates");
            JsonNode date = root.path("date");
            if (!rates.isObject() || !date.isString()) {
                throw invalid(null);
            }
            JsonNode rate = rates.path(to.getCurrencyCode());
            if (rate.isMissingNode()) {
                return Optional.empty();
            }
            if (!rate.isNumber()) {
                throw invalid(null);
            }
            BigDecimal value = rate.decimalValue();
            return Optional.of(new ExchangeRate(from, to, value, LocalDate.parse(date.asString())));
        } catch (JacksonException | DateTimeParseException | IllegalArgumentException e) {
            throw invalid(e);
        }
    }

    private static ExchangeRateUnavailableException invalid(Exception cause) {
        return new ExchangeRateUnavailableException("respuesta no válida", cause);
    }
}
