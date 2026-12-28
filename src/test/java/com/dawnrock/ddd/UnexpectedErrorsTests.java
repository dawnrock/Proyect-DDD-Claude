package com.dawnrock.ddd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.dawnrock.ddd.application.CheckingAccountQueries;
import com.dawnrock.ddd.support.ApiTokens;

/**
 * Lo que ve el cliente cuando algo falla de forma imprevista (#282, OWASP A10:2025). Con un puerto real: la página de
 * error la resuelve el controlador de errores de Spring Boot, al que {@code @WebMvcTest} no llega.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("demo")
@ExtendWith(OutputCaptureExtension.class)
class UnexpectedErrorsTests {

	private static final String SECRET = "detalle interno que nadie debe ver";
	private static final String LOGOUT = "action=\"/logout\"";
	private static final String LEDGER_LINK = "href=\"/bank/general-ledger\"";

	@LocalServerPort
	private int port;

	@Autowired
	private Environment environment;

	@MockitoBean
	private CheckingAccountQueries queries;

	private final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

	@BeforeEach
	void theApplicationFails() {
		when(queries.listAccounts(any())).thenThrow(new IllegalStateException(SECRET));
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
	}

	@Nested
	@DisplayName("En la web")
	class OnTheWeb {

		@BeforeEach
		void signIn() throws Exception {
			signInAs("ada");
		}

		private void signInAs(String username) throws Exception {
			HttpResponse<String> login = submit("/login", send(request("/login?form")).body(),
					"username=" + username + "&password=demo&");
			assertThat(login.headers().firstValue("Location")).hasValue("/");
		}

		/** Envía un formulario con el token CSRF de la página que lo muestra. */
		private HttpResponse<String> submit(String path, String page, String fields) throws Exception {
			Matcher csrf = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(page);
			assertThat(csrf.find()).isTrue();
			return send(request(path).header("Content-Type", "application/x-www-form-urlencoded")
					.POST(HttpRequest.BodyPublishers.ofString(
							fields + "_csrf=" + URLEncoder.encode(csrf.group(1), StandardCharsets.UTF_8))));
		}

		private HttpResponse<String> page(String path, String language) throws Exception {
			return send(request(path).header("Accept", "text/html").header("Accept-Language", language));
		}

		@Test
		@DisplayName("Un fallo imprevisto enseña la página 500 del banco, sin el mensaje de la excepción")
		void anUnexpectedFailureShowsTheBanksPageWithoutTheExceptionMessage(CapturedOutput output) throws Exception {
			HttpResponse<String> response = page("/", "es");

			assertThat(response.statusCode()).isEqualTo(500);
			assertThat(response.body()).contains("Error 500", "Algo ha fallado", "Volver al inicio", "monabank-horizontal")
					.doesNotContain(SECRET, "IllegalStateException", "Whitelabel");
			assertThat(response.headers().firstValue("Content-Security-Policy")).isPresent();
			assertThat(output).as("el fallo entero queda en el log").contains("IllegalStateException: " + SECRET);
		}

		@Test
		@DisplayName("La página 500 sale en el idioma de la petición")
		void theErrorPageFollowsTheLanguageOfTheRequest() throws Exception {
			assertThat(page("/", "en").body()).contains("Something went wrong", "Back to home");
		}

		@Test
		@DisplayName("Un 400 enseña la página genérica con su número, en el idioma de la petición")
		void aBadRequestShowsTheGenericPageWithItsStatus() throws Exception {
			HttpResponse<String> response = page("/accounts/no-es-un-uuid", "es");

			assertThat(response.statusCode()).isEqualTo(400);
			assertThat(response.body()).contains("Error 400", "No podemos atender la petición", "Volver al inicio")
					.doesNotContain("Whitelabel", "no-es-un-uuid");
			assertThat(page("/accounts/no-es-un-uuid", "en").body()).contains("We cannot process the request");
		}

		@Test
		@DisplayName("Una dirección con caracteres no admitidos enseña la misma página genérica")
		void anAddressWithForbiddenCharactersShowsTheSameGenericPage() throws Exception {
			HttpResponse<String> response = page("/login%25", "es");

			assertThat(response.statusCode()).isEqualTo(400);
			assertThat(response.body()).contains("Error 400", "No podemos atender la petición");
		}

		@Test
		@DisplayName("Una dirección que no existe conserva su página 404")
		void anUnknownPathKeepsIts404Page() throws Exception {
			HttpResponse<String> response = page("/no-existe", "es");

			assertThat(response.statusCode()).isEqualTo(404);
			assertThat(response.body()).contains("Error 404", "Página no encontrada");
		}

		@ParameterizedTest(name = "{0}: {1}")
		@CsvSource({"/no-existe, 404", "/accounts/no-es-un-uuid, 400", "/, 500"})
		@DisplayName("Con sesión, la página de error conserva el usuario, y «Cerrar sesión» cierra la sesión (#302)")
		void withASessionTheErrorPageKeepsTheUserAndSigningOutWorks(String path, int status) throws Exception {
			HttpResponse<String> response = page(path, "es");

			assertThat(response.statusCode()).isEqualTo(status);
			assertThat(response.body()).contains("title=\"ada\">ada</span>", LOGOUT).doesNotContain(LEDGER_LINK);
			assertThat(submit("/logout", response.body(), "").headers().firstValue("Location")).hasValue("/login?logout");
			assertThat(page("/no-existe", "es").statusCode()).as("ya sin sesión, lleva al login").isEqualTo(302);
		}

		@Test
		@DisplayName("El administrador también ve «Libro mayor» en la página de error")
		void theAdministratorAlsoSeesTheLedgerLinkOnTheErrorPage() throws Exception {
			signInAs("admin");

			assertThat(page("/no-existe", "es").body()).contains("title=\"admin\">admin</span>", LOGOUT, LEDGER_LINK);
		}

		@Test
		@DisplayName("Una dirección rechazada antes de la seguridad no enseña «Cerrar sesión»: sin token CSRF no funcionaría")
		void anAddressRejectedBeforeTheSecurityShowsNoLogoutThatWouldFail() throws Exception {
			assertThat(page("/login%25", "es").body()).contains("Error 400").doesNotContain(LOGOUT, "header-username");
		}

		@Test
		@DisplayName("La respuesta JSON del controlador de errores no lleva los datos de la cabecera")
		void theJsonOfTheErrorControllerCarriesNoHeaderData() throws Exception {
			assertThat(send(request("/no-existe").header("Accept", "application/json")).body())
					.contains("\"status\":404").doesNotContain("ada", "currentUser", "showGeneralLedger", "csrf");
		}
	}

	@Test
	@DisplayName("Sin sesión, la página de error no enseña usuario ni «Cerrar sesión»")
	void withoutASessionTheErrorPageShowsNoUser() throws Exception {
		HttpResponse<String> response = send(request("/css/no-existe.css").header("Accept", "text/html"));

		assertThat(response.statusCode()).isEqualTo(404);
		assertThat(response.body()).contains("Error 404").doesNotContain(LOGOUT, "header-username");
	}

	@Test
	@DisplayName("En la API, un fallo imprevisto da un 500 con ProblemDetail, en el idioma de la petición y sin el mensaje")
	void inTheApiAnUnexpectedFailureGivesAProblemDetail() throws Exception {
		HttpResponse<String> response = send(request("/api/accounts").header("Accept-Language", "en")
				.header("Authorization", ApiTokens.bearer(http, "http://localhost:" + port, "ada", "demo")));

		assertThat(response.statusCode()).isEqualTo(500);
		assertThat(response.headers().firstValue("Content-Type"))
				.hasValueSatisfying(type -> assertThat(type).startsWith("application/problem+json"));
		assertThat(response.body()).contains("\"title\":\"Unexpected error\"", "\"code\":\"server.unexpected\"")
				.doesNotContain(SECRET);
	}

	@ParameterizedTest
	@ValueSource(strings = {"/api/accounts/%C2%8A%25/deposits", "/api/accounts?x=%FF"})
	@DisplayName("En la API, una dirección mal formada es un 400 de quien la envía, no un fallo imprevisto")
	void inTheApiAMalformedAddressIsABadRequestAndNotAnUnexpectedFailure(String path, CapturedOutput output)
			throws Exception {
		HttpResponse<String> response = send(request(path).header("Accept-Language", "en")
				.header("Authorization", ApiTokens.bearer(http, "http://localhost:" + port, "ada", "demo")));

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.headers().firstValue("Content-Type"))
				.hasValueSatisfying(type -> assertThat(type).startsWith("application/problem+json"));
		assertThat(response.body()).contains("\"title\":\"Invalid request\"", "\"code\":\"request.malformed\"",
				"The request is malformed");
		assertThat(output).doesNotContain("Fallo imprevisto en la API");
	}

	@ParameterizedTest
	@ValueSource(strings = {"include-message", "include-stacktrace", "include-binding-errors"})
	@DisplayName("El controlador de errores de Spring no dice nada de la excepción, aunque DevTools lo active en local")
	void theErrorControllerNeverTellsAnythingAboutTheException(String setting) {
		assertThat(environment.getProperty("spring.web.error." + setting)).isEqualTo("never");
	}
}
