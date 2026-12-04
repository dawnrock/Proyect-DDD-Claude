package com.dawnrock.ddd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.dawnrock.ddd.application.SecurityAlerts;

/**
 * Los eventos de seguridad de extremo a extremo (#232, ADR 0031): diez peticiones a la API con un token que no es
 * válido pasan por la cadena real, dejan diez eventos {@code API_TOKEN_REJECTED} y un solo aviso, en la décima. El
 * aviso es un puerto de salida, así que se simula con Mockito; las respuestas siguen siendo las de siempre.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class SecurityEventsFlowTests {

	private static final int THRESHOLD = 10;

	@LocalServerPort
	private int port;

	@MockitoBean
	private SecurityAlerts alerts;

	private final HttpClient http = HttpClient.newHttpClient();

	private HttpResponse<String> withAnInvalidToken() throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/accounts"))
				.header("Authorization", "Bearer esto-no-es-un-jwt")
				.header("Accept", "application/json")
				.GET()
				.build();
		return http.send(request, HttpResponse.BodyHandlers.ofString());
	}

	@Test
	@DisplayName("Diez tokens no válidos avisan una sola vez, en el décimo, y todas las respuestas siguen siendo 401")
	void tenInvalidTokensAlertOnceOnTheTenthAndKeepAnswering401() throws Exception {
		for (int i = 1; i < THRESHOLD; i++) {
			HttpResponse<String> response = withAnInvalidToken();
			assertThat(response.statusCode()).isEqualTo(401);
			assertThat(response.headers().firstValue("WWW-Authenticate")).hasValueSatisfying(
					value -> assertThat(value).startsWith("Bearer error=\"invalid_token\""));
			assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
					value -> assertThat(value).contains("json"));
		}
		verify(alerts, never()).alert(anyString(), anyInt(), any());

		assertThat(withAnInvalidToken().statusCode()).isEqualTo(401);

		verify(alerts).alert("API_TOKEN_REJECTED", THRESHOLD, Duration.ofMinutes(10));
	}
}
