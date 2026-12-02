package com.dawnrock.ddd.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Ninguna plantilla escribe texto para el usuario sin pasar por los ficheros de mensajes (#225, ADR 0029). Hay tres
 * comprobaciones:
 * <ul>
 * <li>Un texto visible va en un elemento con {@code th:text}/{@code th:utext}, que lo sustituye; el texto estático se
 * queda solo como valor del prototipo. También vale el texto en línea {@code [[#{…}]]}.</li>
 * <li>Un {@code placeholder}, {@code title}, {@code aria-label} o {@code alt} con texto lleva su {@code th:}
 * equivalente.</li>
 * <li>Las expresiones {@code th:} no componen frases con literales ({@code 'Paso ' + …}).</li>
 * </ul>
 * Lee los ficheros del código fuente, como {@code TemplatesCspTests}. La lista blanca es lo que nunca se traduce:
 * marcas, códigos de divisa, separadores y valores de ejemplo.
 */
class TemplatesTextTests {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /** Lo que nunca se traduce: marcas, separadores y valores de ejemplo de los prototipos que sustituye un {@code th:}. */
    private static final Set<String> NEVER_TRANSLATED = Set.of("monA Bank", "Auth0", "·", "12345678Z",
            "ES00 0000 0000 0000 0000 0000");

    private static final Pattern IGNORED = Pattern.compile(
            "<!--.*?-->|<script\\b.*?</script>|<style\\b.*?</style>|<svg\\b.*?</svg>", Pattern.DOTALL);
    /** Un texto entre dos etiquetas, con la etiqueta que lo precede. */
    private static final Pattern TEXT = Pattern.compile("(<[^>]*>)([^<]+)(?=<)");
    private static final Pattern LETTERS = Pattern.compile("\\p{L}{2,}");
    private static final Pattern INLINE_MESSAGES = Pattern.compile("^(\\s*\\[\\[#\\{[^]]+}]]\\s*)+$");
    private static final Pattern TEXT_ATTRIBUTE = Pattern.compile(
            "\\s(placeholder|title|aria-label|alt)=\"([^\"]*)\"");
    private static final Pattern TH_EXPRESSION = Pattern.compile("\\sth:([a-z-]+)=\"([^\"]*)\"");
    /** Los atributos th: que producen texto para el usuario (no URL ni clases). */
    private static final Set<String> TEXT_PRODUCING = Set.of("text", "utext", "title", "aria-label", "placeholder", "alt",
            "value");
    /** Los literales entre comillas simples de una expresión, en orden. */
    private static final Pattern LITERAL = Pattern.compile("'([^']*)'");
    /**
     * Un literal que parece texto: una palabra con mayúscula inicial ({@code 'Cuentas'}), o varias palabras con
     * minúsculas ({@code 'Paso '}). No lo es una lista de ids o de clases ({@code 'email-help email-error'}).
     */
    private static final Pattern PHRASE = Pattern.compile("\\p{Lu}\\p{Ll}+.*|.*\\p{Ll}+ \\p{L}.*");
    /** Una sustitución literal de Thymeleaf ({@code |Paso ${x}|}): solo puede llevar expresiones y separadores. */
    private static final Pattern LITERAL_TEMPLATE = Pattern.compile("\\|([^|]*)\\|");
    private static final Pattern EXPRESSIONS = Pattern.compile("[$#@*]\\{[^}]*}");
    /** Patrones de fecha, que no son texto para el usuario. */
    private static final Pattern DATE_PATTERN = Pattern.compile("'[dMyHms/:. ]+'");

    static Stream<Path> templates() throws IOException {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            List<Path> html = files.filter(file -> file.toString().endsWith(".html")).toList();
            assertThat(html).isNotEmpty();
            return html.stream();
        }
    }

    @ParameterizedTest
    @MethodSource("templates")
    @DisplayName("Ningún texto visible de una plantilla está fijo: lo pone #{…}")
    void noVisibleTextIsHardCoded(Path template) throws IOException {
        String html = read(template);
        List<String> hardCoded = new ArrayList<>();
        Matcher text = TEXT.matcher(html);
        while (text.find()) {
            String tag = text.group(1);
            String content = text.group(2).strip();
            boolean translated = tag.startsWith("<") && !tag.startsWith("</")
                    && (tag.contains(" th:text=\"") || tag.contains(" th:utext=\""));
            if (!translated && isHumanText(content) && !INLINE_MESSAGES.matcher(content).matches()) {
                hardCoded.add(content);
            }
        }

        assertThat(hardCoded).as("textos fijos en %s", template).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("templates")
    @DisplayName("Un placeholder, title, aria-label o alt con texto lleva su th: equivalente")
    void textAttributesHaveTheirThCounterpart(Path template) throws IOException {
        String html = read(template);
        List<String> hardCoded = new ArrayList<>();
        Matcher tag = Pattern.compile("<[^>]+>").matcher(html);
        while (tag.find()) {
            Matcher attribute = TEXT_ATTRIBUTE.matcher(tag.group());
            while (attribute.find()) {
                String name = attribute.group(1);
                if (isHumanText(attribute.group(2)) && !tag.group().contains(" th:" + name + "=\"")) {
                    hardCoded.add(name + "=\"" + attribute.group(2) + "\"");
                }
            }
        }

        assertThat(hardCoded).as("atributos con texto fijo en %s", template).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("templates")
    @DisplayName("Las expresiones th: no componen frases con literales")
    void thExpressionsDoNotBuildPhrasesFromLiterals(Path template) throws IOException {
        String html = read(template);
        List<String> phrases = new ArrayList<>();
        Matcher expression = TH_EXPRESSION.matcher(html);
        while (expression.find()) {
            Matcher literal = LITERAL.matcher(DATE_PATTERN.matcher(expression.group(2)).replaceAll("''"));
            while (literal.find()) {
                String content = literal.group(1);
                if (!content.contains("-") && PHRASE.matcher(content).matches()) {
                    phrases.add(literal.group());
                }
            }
            Matcher substitution = LITERAL_TEMPLATE.matcher(expression.group(2));
            while (TEXT_PRODUCING.contains(expression.group(1)) && substitution.find()) {
                if (LETTERS.matcher(EXPRESSIONS.matcher(substitution.group(1)).replaceAll("")).find()) {
                    phrases.add(substitution.group());
                }
            }
        }

        assertThat(phrases).as("literales con texto en %s", template).isEmpty();
    }

    private static boolean isHumanText(String text) {
        String stripped = text.strip();
        return !NEVER_TRANSLATED.contains(stripped) && LETTERS.matcher(stripped).find();
    }

    private static String read(Path template) throws IOException {
        return IGNORED.matcher(Files.readString(template, StandardCharsets.UTF_8)).replaceAll("");
    }
}
