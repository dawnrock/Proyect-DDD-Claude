package com.dawnrock.ddd.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;

import com.dawnrock.ddd.adapter.in.ErrorMessages;

/** La zona en la que la web muestra las fechas sale de {@code app.display-time-zone} (#238). */
class WebFormatZoneConfigTests {

    private static final Instant WINTER_NINE_UTC = Instant.parse("2026-01-15T09:00:00Z");

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withBean(MessageSource.class, WebFormatZoneConfigTests::bundles)
            .withBean(ErrorMessages.class)
            .withBean(WebFormat.class);

    @AfterEach
    void resetLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static ResourceBundleMessageSource bundles() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("i18n/messages");
        source.setDefaultEncoding("UTF-8");
        return source;
    }

    @Test
    @DisplayName("La web muestra las fechas en la zona configurada")
    void datesAreShownInTheConfiguredZone() {
        LocaleContextHolder.setLocale(Locale.of("es"));

        context.withPropertyValues("app.display-time-zone=America/New_York").run(ctx ->
                assertThat(ctx.getBean(WebFormat.class).dateTime(WINTER_NINE_UTC)).isEqualTo("15/01/2026 04:00"));
    }

    @Test
    @DisplayName("Sin zona configurada, la web muestra las fechas en hora de Madrid")
    void withoutAZoneDatesAreShownInMadridTime() {
        LocaleContextHolder.setLocale(Locale.of("es"));

        context.run(ctx ->
                assertThat(ctx.getBean(WebFormat.class).dateTime(WINTER_NINE_UTC)).isEqualTo("15/01/2026 10:00"));
    }

    @Test
    @DisplayName("Una zona que no existe impide arrancar la aplicación")
    void anUnknownZonePreventsTheApplicationFromStarting() {
        context.withPropertyValues("app.display-time-zone=Mars/Olympus").run(ctx ->
                assertThat(ctx).hasFailed().getFailure().rootCause().hasMessageContaining("Mars/Olympus"));
    }
}
