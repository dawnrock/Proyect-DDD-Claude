package com.dawnrock.ddd.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Cada plantilla declara el idioma de la página con el de la petición (#223, ADR 0029): {@code <html>} lleva
 * {@code th:lang="${#locale.language}"}. El {@code lang} estático se queda como valor del prototipo. Lee los ficheros
 * del código fuente, así que vale para cualquier plantilla nueva.
 */
class TemplatesLangTests {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Pattern HTML_TAG = Pattern.compile("<html\\b[^>]*>");
    private static final String LOCALE_LANG = "th:lang=\"${#locale.language}\"";

    static Stream<Path> templates() throws IOException {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            List<Path> html = files.filter(file -> file.toString().endsWith(".html")).toList();
            assertThat(html).isNotEmpty();
            return html.stream();
        }
    }

    @ParameterizedTest
    @MethodSource("templates")
    @DisplayName("El <html> de cada plantilla toma el idioma de la petición")
    void everyTemplateTakesTheLanguageOfTheRequest(Path template) throws IOException {
        Matcher html = HTML_TAG.matcher(Files.readString(template, StandardCharsets.UTF_8));

        assertThat(html.find()).as("%s no tiene <html>", template).isTrue();
        assertThat(html.group()).as(template.toString()).contains(LOCALE_LANG);
    }
}
