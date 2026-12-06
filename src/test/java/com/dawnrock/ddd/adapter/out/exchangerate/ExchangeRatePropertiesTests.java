package com.dawnrock.ddd.adapter.out.exchangerate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.net.URI;
import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ExchangeRatePropertiesTests {

    @Test
    @DisplayName("Sin configurar usa la dirección de Frankfurter y 5 segundos de espera")
    void withoutConfigurationItUsesFrankfurterAndFiveSeconds() {
        ExchangeRateProperties properties = new ExchangeRateProperties(null, null);

        assertThat(properties.baseUrl()).isEqualTo(URI.create("https://api.frankfurter.dev/v1"));
        assertThat(properties.timeout()).isEqualTo(Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("Conserva la dirección y la espera configuradas")
    void itKeepsTheConfiguredAddressAndTimeout() {
        ExchangeRateProperties properties =
                new ExchangeRateProperties(URI.create("http://localhost:9000/v1"), Duration.ofSeconds(2));

        assertThat(properties.baseUrl()).isEqualTo(URI.create("http://localhost:9000/v1"));
        assertThat(properties.timeout()).isEqualTo(Duration.ofSeconds(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://example.org/v1", "api.frankfurter.dev/v1", "/v1"})
    @DisplayName("La dirección debe ser una URL http o https absoluta")
    void theAddressMustBeAnAbsoluteHttpOrHttpsUrl(String address) {
        assertThatExceptionOfType(IllegalStateException.class)
                .isThrownBy(() -> new ExchangeRateProperties(URI.create(address), null));
    }

    @Test
    @DisplayName("La espera máxima debe ser positiva")
    void theTimeoutMustBePositive() {
        assertThatExceptionOfType(IllegalStateException.class)
                .isThrownBy(() -> new ExchangeRateProperties(null, Duration.ZERO));
    }
}
