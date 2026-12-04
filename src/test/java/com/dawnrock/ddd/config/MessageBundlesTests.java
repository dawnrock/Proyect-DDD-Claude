package com.dawnrock.ddd.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.dawnrock.ddd.adapter.in.SupportedLocales;

/**
 * Guarda de los ficheros de mensajes (#223, ADR 0029): cada traducción tiene exactamente las claves de
 * {@code messages.properties} (el español, idioma por defecto), ninguna vacía, y solo hay ficheros de idiomas
 * soportados. Lee los ficheros del código fuente en UTF-8, igual que {@code spring.messages.encoding}.
 */
class MessageBundlesTests {

    private static final Path BUNDLES = Path.of("src/main/resources/i18n");
    private static final Path DEFAULT_BUNDLE = BUNDLES.resolve("messages.properties");
    private static final Pattern POSITIONAL = Pattern.compile("\\{\\d+[,}]");
    /** Un apóstrofo que no forma parte de un par {@code ''}. */
    private static final Pattern LONE_APOSTROPHE = Pattern.compile("(?<!')'(?!')");
    private static final Pattern TRANSLATION = Pattern.compile("messages_([a-z]{2})\\.properties");

    static Stream<Path> translations() throws IOException {
        try (Stream<Path> files = Files.list(BUNDLES)) {
            List<Path> translations = files.filter(file -> TRANSLATION.matcher(file.getFileName().toString()).matches())
                    .sorted().toList();
            assertThat(translations).isNotEmpty();
            return translations.stream();
        }
    }

    @ParameterizedTest
    @MethodSource("translations")
    @DisplayName("Cada traducción tiene exactamente las claves del fichero en español")
    void everyTranslationHasExactlyTheKeysOfTheDefaultBundle(Path translation) throws IOException {
        Set<String> expected = keysOf(DEFAULT_BUNDLE);
        Set<String> actual = keysOf(translation);

        Set<String> missing = new TreeSet<>(expected);
        missing.removeAll(actual);
        Set<String> extra = new TreeSet<>(actual);
        extra.removeAll(expected);

        assertThat(missing).as("claves que faltan en %s", translation.getFileName()).isEmpty();
        assertThat(extra).as("claves que sobran en %s", translation.getFileName()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("bundles")
    @DisplayName("Ningún fichero de mensajes tiene textos vacíos")
    void noBundleHasBlankTexts(Path bundle) throws IOException {
        Properties messages = load(bundle);

        assertThat(messages.stringPropertyNames())
                .as("claves sin texto en %s", bundle.getFileName())
                .filteredOn(key -> messages.getProperty(key).isBlank())
                .isEmpty();
    }

    @ParameterizedTest
    @MethodSource("translations")
    @DisplayName("Solo hay ficheros de mensajes de idiomas soportados")
    void everyTranslationIsForASupportedLanguage(Path translation) {
        Matcher matcher = TRANSLATION.matcher(translation.getFileName().toString());
        assertThat(matcher.matches()).isTrue();

        assertThat(SupportedLocales.all()).extracting(Locale::getLanguage).contains(matcher.group(1));
    }

    @ParameterizedTest
    @MethodSource("bundles")
    @DisplayName("Las validaciones no llevan datos {0}: las comparte Bean Validation, que no los rellena (#224)")
    void validationTextsCarryNoPositionalData(Path bundle) throws IOException {
        Properties messages = load(bundle);

        assertThat(messages.stringPropertyNames())
                .as("claves validation.* con {0}, {1}… en %s", bundle.getFileName())
                .filteredOn(key -> key.startsWith("validation.") && POSITIONAL.matcher(messages.getProperty(key)).find())
                .isEmpty();
    }

    @ParameterizedTest
    @MethodSource("bundles")
    @DisplayName("Con datos {0} los apóstrofos van dobles (''), y sin datos, sencillos: así los deja MessageFormat (#226)")
    void apostrophesAreDoubledOnlyInTextsWithPositionalData(Path bundle) throws IOException {
        Properties messages = load(bundle);

        assertThat(messages.stringPropertyNames())
                .as("claves con apóstrofos mal escritos en %s", bundle.getFileName())
                .filteredOn(key -> {
                    String text = messages.getProperty(key);
                    return POSITIONAL.matcher(text).find() ? LONE_APOSTROPHE.matcher(text).find() : text.contains("''");
                })
                .isEmpty();
    }

    @Test
    @DisplayName("Cada idioma soportado, salvo el español, tiene su fichero de mensajes")
    void everySupportedLanguageHasItsTranslation() {
        assertThat(SupportedLocales.all())
                .filteredOn(locale -> !locale.equals(SupportedLocales.DEFAULT))
                .allSatisfy(locale -> assertThat(BUNDLES.resolve("messages_" + locale.getLanguage() + ".properties"))
                        .as("fichero de mensajes de %s", locale)
                        .exists());
    }

    @Test
    @DisplayName("Los ficheros se leen en UTF-8: las tildes llegan tal cual")
    void bundlesAreReadAsUtf8() throws IOException {
        assertThat(load(DEFAULT_BUNDLE).getProperty("language.es")).isEqualTo("Español");
    }

    static Stream<Path> bundles() throws IOException {
        return Stream.concat(Stream.of(DEFAULT_BUNDLE), translations());
    }

    private static Set<String> keysOf(Path bundle) throws IOException {
        return new TreeSet<>(load(bundle).stringPropertyNames());
    }

    private static Properties load(Path bundle) throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(bundle, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        return properties;
    }
}
