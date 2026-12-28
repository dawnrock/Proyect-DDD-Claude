package com.dawnrock.ddd.adapter.in.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.apache.tomcat.util.http.InvalidParameterException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.web.servlet.i18n.FixedLocaleResolver;

import com.dawnrock.ddd.adapter.in.ErrorMessages;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** El 500 de la API cuando algo falla de forma imprevista (#282, OWASP A10:2025), sin levantar Spring. */
@ExtendWith(OutputCaptureExtension.class)
class ApiUnexpectedErrorFilterTests {

    private static final String SECRET = "detalle interno que nadie debe ver";

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/accounts");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private static ApiUnexpectedErrorFilter filter(String language) {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("i18n/messages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        return new ApiUnexpectedErrorFilter(new ErrorMessages(source),
                new FixedLocaleResolver(Locale.forLanguageTag(language)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            es | Error inesperado  | No se ha podido completar la petición por un problema nuestro: comprueba si llegó a hacerse antes de repetirla
            en | Unexpected error  | The request could not be completed because of a problem on our side: check whether it was carried out before repeating it
            """)
    @DisplayName("Un fallo imprevisto da un 500 con ProblemDetail en el idioma de la petición, sin el mensaje de la excepción")
    void anUnexpectedFailureBecomesA500ProblemDetail(String language, String title, String detail) throws Exception {
        filter(language).doFilter(request, response, (req, res) -> {
            throw new IllegalStateException(SECRET);
        });

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(response.getContentAsString()).doesNotContain(SECRET);
        JsonNode problem = JsonMapper.builder().build().readTree(response.getContentAsByteArray());
        assertThat(problem.get("title").asString()).isEqualTo(title);
        assertThat(problem.get("detail").asString()).isEqualTo(detail);
        assertThat(problem.get("status").asInt()).isEqualTo(500);
        assertThat(problem.get("code").asString()).isEqualTo("server.unexpected");
    }

    @Test
    @DisplayName("Lo que ya se había escrito sin enviar se descarta, pero las cabeceras de seguridad se conservan")
    void whatWasWrittenIsDiscardedButTheHeadersStay() throws Exception {
        filter("es").doFilter(request, response, (req, res) -> {
            response.setHeader("X-Content-Type-Options", "nosniff");
            res.getOutputStream().write("[{\"a medias\":".getBytes(StandardCharsets.UTF_8));
            throw new ServletException("envoltorio", new IllegalStateException(SECRET));
        });

        assertThat(response.getContentAsString()).startsWith("{\"type\"").doesNotContain("a medias", SECRET);
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    @DisplayName("El fallo completo queda en el log")
    void theWholeFailureIsLogged(CapturedOutput output) throws Exception {
        filter("es").doFilter(request, response, (req, res) -> {
            throw new IllegalStateException(SECRET);
        });

        assertThat(output).contains("ERROR", "Fallo imprevisto en la API", "IllegalStateException: " + SECRET,
                "at com.dawnrock.ddd.adapter.in.rest.ApiUnexpectedErrorFilterTests");
    }

    @Test
    @DisplayName("Con la respuesta ya enviada, la excepción sigue su camino: no se puede reescribir")
    void withTheResponseAlreadySentTheExceptionGoesOn() {
        FilterChain chain = (req, res) -> {
            res.flushBuffer();
            throw new IllegalStateException(SECRET);
        };

        assertThatExceptionOfType(IllegalStateException.class)
                .isThrownBy(() -> filter("es").doFilter(request, response, chain)).withMessage(SECRET);
    }

    @Test
    @DisplayName("Un cliente que corta la conexión no es un fallo de la aplicación: la excepción sigue su camino")
    void aClientThatLeavesIsNotAnUnexpectedFailure(CapturedOutput output) {
        FilterChain chain = (req, res) -> {
            throw new IOException("conexión cortada");
        };

        assertThatExceptionOfType(IOException.class)
                .isThrownBy(() -> filter("es").doFilter(request, response, chain));
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(output).doesNotContain("Fallo imprevisto en la API");
    }

    @Test
    @DisplayName("Una petición que va bien no se toca")
    void aRequestThatGoesWellIsNotTouched() throws Exception {
        filter("es").doFilter(request, response, (req, res) -> res.getOutputStream().write('1'));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("1");
    }

    @Test
    @DisplayName("Un parámetro que no se puede descodificar es un 400 de quien lo envía, no un fallo imprevisto")
    void aParameterThatCannotBeDecodedIsABadRequest(CapturedOutput output) throws Exception {
        filter("es").doFilter(request, response, (req, res) -> {
            throw new ServletException(new InvalidParameterException("parámetro " + SECRET));
        });

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString(StandardCharsets.UTF_8))
                .contains("\"title\":\"Petición no válida\"", "\"code\":\"request.malformed\"").doesNotContain(SECRET);
        assertThat(output).doesNotContain("Fallo imprevisto en la API");
    }

    @Test
    @DisplayName("Lo que rechaza el cortafuegos de Spring Security sigue su camino: lo responde ApiMalformedRequests")
    void whatTheFirewallRejectsGoesOn(CapturedOutput output) {
        FilterChain chain = (req, res) -> {
            throw new ServletException(new RequestRejectedException("cabecera no admitida"));
        };

        assertThatExceptionOfType(ServletException.class)
                .isThrownBy(() -> filter("es").doFilter(request, response, chain));
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(output).doesNotContain("Fallo imprevisto en la API");
    }

    @Test
    @DisplayName("Un cuerpo demasiado grande sigue su camino: Tomcat responde 413, no es una petición mal formada")
    void aBodyThatIsTooLargeKeepsTomcats413(CapturedOutput output) {
        FilterChain chain = (req, res) -> {
            throw new InvalidParameterException("demasiado grande", HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
        };

        assertThatExceptionOfType(InvalidParameterException.class)
                .isThrownBy(() -> filter("es").doFilter(request, response, chain));
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(output).doesNotContain("Fallo imprevisto en la API");
    }
}
