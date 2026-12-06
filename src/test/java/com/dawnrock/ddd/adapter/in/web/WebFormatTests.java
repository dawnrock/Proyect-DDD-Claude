package com.dawnrock.ddd.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;

import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.adapter.in.SupportedLocales;

class WebFormatTests {

    private final WebFormat fmt = new WebFormat(new ErrorMessages(bundles()), ZoneId.of("Europe/Madrid"));

    @AfterEach
    void resetLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    /** Igual que {@code spring.messages.*} de {@code application.properties}. */
    private static ResourceBundleMessageSource bundles() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("i18n/messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    @ParameterizedTest(name = "{0} {1} → {2}")
    @CsvSource(delimiter = '|', value = {
            "1000.00  | EUR | 1.000,00 €",
            "250      | EUR | 250,00 €",
            "1234567.5| EUR | 1.234.567,50 €",
            "0.00     | EUR | 0,00 €",
            "-970.00  | EUR | −970,00 €"})
    @DisplayName("Un importe se muestra en formato español, con separador de miles y el símbolo de la divisa")
    void anAmountIsShownInSpanishFormat(String amount, String currency, String expected) {
        LocaleContextHolder.setLocale(Locale.of("es"));

        assertThat(fmt.money(new BigDecimal(amount.strip()), currency.strip())).isEqualTo(expected);
    }

    @Test
    @DisplayName("Un importe en otra divisa usa su símbolo")
    void anAmountInAnotherCurrencyUsesItsSymbol() {
        LocaleContextHolder.setLocale(Locale.of("es"));

        assertThat(fmt.money(new BigDecimal("5.5"), "USD")).startsWith("5,50 ").doesNotContain("€");
    }

    @Test
    @DisplayName("Un movimiento muestra el importe con signo: + si suma y − si resta")
    void aTransactionShowsTheSignedAmount() {
        LocaleContextHolder.setLocale(Locale.of("es"));

        assertThat(fmt.signedMoney(new BigDecimal("25.00"), "EUR", true)).isEqualTo("+25,00 €");
        assertThat(fmt.signedMoney(new BigDecimal("1200.00"), "EUR", false)).isEqualTo("−1.200,00 €");
    }

    @ParameterizedTest(name = "{0}: {1} → {2}")
    @CsvSource(delimiter = '|', value = {
            "en | 1000.00 | €1,000.00",
            "en | -25.00  | −€25.00",
            "en | 0.5     | €0.50",
            "ca | 1000.00 | 1.000,00 €",
            "ca | -25.00  | −25,00 €",
            "eu | 1000.00 | 1.000,00 €",
            "eu | -25.00  | −25,00 €",
            "fr | 1000.00 | 1.000,00 €"})
    @DisplayName("Un importe sigue el formato del idioma: en inglés, el británico; en otro idioma, el español (#226)")
    void anAmountFollowsTheFormatOfTheLanguage(String language, String amount, String expected) {
        LocaleContextHolder.setLocale(Locale.of(language));

        assertThat(fmt.money(new BigDecimal(amount), "EUR")).isEqualTo(expected);
    }

    @Test
    @DisplayName("Cada idioma soportado tiene su país de formato: uno nuevo no se queda en español sin avisar (#226)")
    void everySupportedLanguageHasItsFormattingCountry() {
        assertThat(SupportedLocales.all()).allSatisfy(locale ->
                assertThat(WebFormat.regional(locale.getLanguage()).getLanguage()).as(locale.getLanguage())
                        .isEqualTo(locale.getLanguage()));
    }

    @Test
    @DisplayName("Cada idioma soportado tiene su importe esperado (#226)")
    void everySupportedLanguageHasItsExpectedAmount() {
        Map<String, String> expected = Map.of("es", "1.000,50 €", "en", "€1,000.50", "ca", "1.000,50 €",
                "eu", "1.000,50 €");

        assertThat(SupportedLocales.all()).extracting(Locale::getLanguage)
                .containsExactlyInAnyOrderElementsOf(expected.keySet());
        expected.forEach((language, amount) -> {
            LocaleContextHolder.setLocale(Locale.of(language));
            assertThat(fmt.money(new BigDecimal("1000.50"), "EUR")).as(language).isEqualTo(amount);
        });
    }

    @Test
    @DisplayName("Un símbolo de letras delante del número lleva un espacio sin ruptura: CHF 1,000.00 (#226)")
    void aLetterSymbolBeforeTheNumberCarriesANonBreakingSpace() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);

        assertThat(fmt.money(new BigDecimal("1000"), "CHF")).isEqualTo("CHF\u00A01,000.00");
    }

    @Test
    @DisplayName("En inglés, un movimiento lleva el signo delante del símbolo (#226)")
    void inEnglishATransactionCarriesTheSignBeforeTheSymbol() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);

        assertThat(fmt.signedMoney(new BigDecimal("25.00"), "EUR", true)).isEqualTo("+€25.00");
        assertThat(fmt.signedMoney(new BigDecimal("1200.00"), "EUR", false)).isEqualTo("−€1,200.00");
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"es, 07/03/2026 09:05", "ca, 07/03/2026 09:05", "en, 07/03/2026 09:05", "eu, 2026/03/07 09:05",
            "fr, 07/03/2026 09:05"})
    @DisplayName("Una fecha sigue el formato del idioma: en euskera, el año primero (#226)")
    void aDateFollowsTheFormatOfTheLanguage(String language, String expected) {
        LocaleContextHolder.setLocale(Locale.of(language));

        assertThat(fmt.dateTime(Instant.parse("2026-03-07T08:05:00Z"))).isEqualTo(expected);
    }

    @Test
    @DisplayName("Un movimiento de las 09:00 UTC en invierno se muestra a las 10:00, hora de Madrid (#238)")
    void aWinterTransactionIsShownInMadridTime() {
        LocaleContextHolder.setLocale(Locale.of("es"));

        assertThat(fmt.dateTime(Instant.parse("2026-01-15T09:00:00Z"))).isEqualTo("15/01/2026 10:00");
    }

    @Test
    @DisplayName("Un movimiento de las 09:00 UTC en verano se muestra a las 11:00, hora de verano de Madrid (#238)")
    void aSummerTransactionIsShownInMadridSummerTime() {
        LocaleContextHolder.setLocale(Locale.of("es"));

        assertThat(fmt.dateTime(Instant.parse("2026-07-15T09:00:00Z"))).isEqualTo("15/07/2026 11:00");
    }

    @ParameterizedTest(name = "{0}: {1} → {2}")
    @CsvSource(delimiter = '|', value = {
            "es | 1.16415    | 1,16415",
            "es | 1.17       | 1,17",
            "es | 0.123456789 | 0,12345679",
            "en | 1.16415    | 1.16415",
            "en | 1234.5     | 1,234.50"})
    @DisplayName("Un tipo de cambio se muestra con al menos dos decimales y hasta ocho, según el idioma (#257)")
    void anExchangeRateIsShownWithTwoToEightDecimals(String language, String rate, String expected) {
        LocaleContextHolder.setLocale(Locale.of(language));

        assertThat(fmt.rate(new BigDecimal(rate.strip()))).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}: {1} → {2}")
    @CsvSource(delimiter = '|', value = {
            "es | 0.005 | 0,5 %",
            "es | 0.02  | 2 %",
            "en | 0.005 | 0.5%"})
    @DisplayName("Un margen en forma de fracción se muestra como porcentaje (#257)")
    void aMarginIsShownAsAPercentage(String language, String margin, String expected) {
        LocaleContextHolder.setLocale(Locale.of(language));

        assertThat(fmt.percent(new BigDecimal(margin.strip())).replace('\u00A0', ' ')).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"es, 05/12/2026", "en, 05/12/2026", "eu, 2026/12/05"})
    @DisplayName("El día de un tipo de cambio sigue el formato del idioma (#257)")
    void theDayOfAnExchangeRateFollowsTheFormatOfTheLanguage(String language, String expected) {
        LocaleContextHolder.setLocale(Locale.of(language));

        assertThat(fmt.date(java.time.LocalDate.of(2026, 12, 5))).isEqualTo(expected);
    }

    @Test
    @DisplayName("La hora de caducidad de una cotización se muestra con segundos en la zona de presentación (#257, #238)")
    void theExpiryTimeIsShownWithSecondsInThePresentationZone() {
        LocaleContextHolder.setLocale(Locale.of("es"));

        assertThat(fmt.time(Instant.parse("2026-12-06T09:00:30Z"))).isEqualTo("10:00:30");
    }

    @Test
    @DisplayName("El IBAN abreviado muestra los cuatro primeros y los cuatro últimos caracteres")
    void theMaskedIbanShowsTheFirstFourAndTheLastFour() {
        assertThat(fmt.maskedIban("ES7921000813610123456789")).isEqualTo("ES79\u00A0••••\u00A06789");
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"RETAIL, Minorista", "HIGH_NET_WORTH, Alto patrimonio", "OTHER, OTHER"})
    @DisplayName("El segmento se muestra con su etiqueta en español y un código desconocido se muestra tal cual")
    void theSegmentIsShownWithItsSpanishLabel(String segment, String expected) {
        LocaleContextHolder.setLocale(Locale.of("es"));

        assertThat(fmt.segment(segment)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"RETAIL, Retail", "HIGH_NET_WORTH, High net worth", "OTHER, OTHER"})
    @DisplayName("En inglés, el segmento se muestra con su etiqueta en inglés (#225)")
    void inEnglishTheSegmentIsShownWithItsEnglishLabel(String segment, String expected) {
        LocaleContextHolder.setLocale(Locale.ENGLISH);

        assertThat(fmt.segment(segment)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"Grace Hopper, GH", "ada lovelace byron, AL", "'  Alan   Turing ', AT", "Ada, A"})
    @DisplayName("Las iniciales son las de las dos primeras palabras del titular, en mayúsculas")
    void theInitialsAreThoseOfTheFirstTwoWords(String holder, String expected) {
        assertThat(fmt.initials(holder)).isEqualTo(expected);
    }
}
