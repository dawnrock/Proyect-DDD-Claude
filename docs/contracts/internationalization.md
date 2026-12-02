# Contract: Internationalization base

- **Issue:** [#223](https://github.com/dawnrock/Proyect-DDD-Claude/issues/223) · **Plan:** in the comments of issue [#223](https://github.com/dawnrock/Proyect-DDD-Claude/issues/223)
- **Status:** frozen in the T0 commit
- **Agreed by:** lead (implemented with `/implement-plan` at the user's choice; no team rounds)

Later issues build on it: #224 (errors), #225 (templates and web messages) and #226 (Catalan, Basque and formats). ADR 0029 records the decisions.

## No application service

Choosing a language is about how requests come in, so nothing in `application` or the domain changes. The shared pieces live in the **root of `adapter.in`**, the support package used by both the REST and the web adapters:

```java
public final class SupportedLocales {
    public static final Locale DEFAULT;                 // es
    public static List<Locale> all();                   // es, en, ca, eu (ca and eu since #226)
    public static boolean isSupported(Locale locale);   // by language only
    public static Locale bestMatch(String acceptLanguage); // Locale.lookup over all(); null, blank or malformed -> DEFAULT
}

@Configuration
public class LocaleConfiguration implements WebMvcConfigurer {
    public static final String PARAM = "lang";          // ?lang=en
    public static final String COOKIE = "lang";
    public LocaleResolver localeResolver();             // bean name "localeResolver"
    void addInterceptors(InterceptorRegistry registry); // LocaleChangeInterceptor(PARAM), invalid values ignored
}
```

## How a request's locale is chosen

The same resolver serves the API and the web, because they share the `DispatcherServlet`:

1. **`?lang=xx`** on any request, if `xx` is supported. It sets the locale and the cookie. An unsupported or malformed value is ignored.
2. **The `lang` cookie**, if its value is supported.
3. **`Accept-Language`**: the best supported match.
4. **`es`.**

An unsupported or malformed value never causes a 400 or 500.

The **cookie** is `lang`, holds the language tag (`en`), and lasts one year. It is `HttpOnly` and `SameSite=Lax`.

## Message bundles

- **Location:** `src/main/resources/i18n/messages.properties` holds Spanish, the default and fallback bundle. `messages_en.properties` holds English, `messages_ca.properties` Catalan and `messages_eu.properties` Basque (#226).
- **Encoding:** UTF-8 (`spring.messages.encoding`).
- **`spring.messages.fallback-to-system-locale=false`:** a server whose default locale is English still falls back to Spanish.
- **Keys:** `area.concept.detail`, lower case, with words joined by hyphens.
- **Same keys everywhere:** every bundle has exactly the keys of `messages.properties`, and none is blank (`MessageBundlesTests`).
- **Language names** are written in their own language in every bundle, because that is how a speaker recognises them.
- **Bean Validation** messages use `message = "{key}"` and resolve from these bundles in the request's locale.

Common keys created by this contract:

| Key | es | en |
| --- | -- | -- |
| `layout.logout` | Cerrar sesión | Sign out |
| `layout.language` | Idioma | Language |
| `language.es` | Español | Español |
| `language.en` | English | English |
| `language.ca` | Català | Català |
| `language.eu` | Euskara | Euskara |

## REST (fragment of `docs/api/openapi.yaml`)

`components.parameters.AcceptLanguage` is an optional header parameter, referenced from every operation:

```yaml
AcceptLanguage:
  name: Accept-Language
  in: header
  required: false
  description: Preferred language of the response texts. Supported: `es` (default), `en`, `ca` and `eu`; anything else falls back to `es`.
  schema:
    type: string
  examples:
    spanish: { value: es }
    english: { value: en-GB,en;q=0.9 }
```

The response bodies do not change in #223. From #224, error texts follow this header.

## Screens (web)

| Where | Fragment | Shows |
| ----- | -------- | ----- |
| Header of every page | `fragments/language :: selector` | the language selector, outside the logout form, so it shows signed in or not |
| `login.html` without the header (the doors) | `fragments/language :: selector` | the same selector, in the top-right corner; one selector per page |
| `<html>` of every template | — | `th:lang="${#locale.language}"` |

The selector:

```html
<nav class="language-selector" aria-label="Idioma">              <!-- #{layout.language} -->
  <a href="?lang=es" hreflang="es" lang="es" aria-label="Español" aria-current="true">
    <span class="d-md-none" aria-hidden="true">ES</span>          <!-- mobile: code -->
    <span class="d-none d-md-inline" aria-hidden="true">Español</span>  <!-- md and up: name -->
  </a>
  · <a href="?lang=en" hreflang="en" lang="en" aria-label="English">…</a>
  · <a href="?lang=ca" hreflang="ca" lang="ca" aria-label="Català">…</a>
  · <a href="?lang=eu" hreflang="eu" lang="eu" aria-label="Euskara">…</a>
</nav>
```

- **The links** are plain links with a relative query. They keep the current path, work without JavaScript, and with `hx-boost` the page is swapped in place.
- **The current language** carries `aria-current="true"`.
- **The list of languages** in the fragment repeats `SupportedLocales.all()`: Thymeleaf 3.1 does not allow static calls. `LanguageSelectorTests` fails if they differ.
- **`<html lang>` after an htmx navigation:** htmx only swaps the `<body>`, so `app.js` copies the `lang` of the incoming page onto `<html>` (`htmx:beforeSwap`). Without it, a screen reader would read the new language with the old one's voice.

## Changes

- 2026-12-01 (lead, T3): the cookie is not marked `Secure`. `CookieLocaleResolver` takes a fixed flag, not one per request, and the cookie holds no secret. A malformed cookie is ignored (`rejectInvalidCookies=false`) instead of failing the request.
- 2026-12-01 (lead, T7 and T9): `app.js` keeps `<html lang>` in step with the page after an htmx navigation. The Playwright check showed it stayed at the previous language. In the header, the selector and the logout form share a container with `ms-auto`, so on a narrow phone with a long username the block wraps to the right. The `SupportedLocales` and `LocaleConfiguration` members are `public`, because tests in other packages use them.
- 2026-12-02 (#226): Catalan and Basque added. With four languages, the selector still fits on one line at 375 px (codes) and from `md` (names). `WebFormat` formats amounts and dates by language (ADR 0029, "Formats by language").
