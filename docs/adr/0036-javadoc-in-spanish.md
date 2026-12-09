# 0036 · Javadoc in Spanish: complete comments and a translated site

- **Status:** accepted · 2026-12-09
- **Issue:** #269 · **Related:** [ADR 0009](0009-domain-without-lombok.md) (Lombok), [ADR 0020](0020-static-analysis.md) (static analysis), [ADR 0029](0029-internationalization.md) (user-facing texts)

## Context

Almost every production class already had a Javadoc comment, written in Spanish, but many methods, parameters and return values had none: `javadoc -Xdoclint:all` reported 1144 warnings on 2026-12-09 (277 elements with no comment, 595 missing `@param`, 201 missing `@return`). The project had no Javadoc build. The user decided (2026-12-09) that:

- the Javadoc comments are written **in Spanish**, like the existing ones; the repository documentation (`docs/`, README, ADR, OpenAPI) stays in English;
- the generated **site is in Spanish too**, its fixed texts included;
- the missing comments are written by **sub-agents running the Haiku model**, which is cheaper than doing it in the main session, and reviewed by Claude.

Two facts shape the solution. Java 21's standard doclet only ships German, Japanese and Chinese translations: with `-locale es` the comments are Spanish but «Method Summary», «Parameters:» or the search box stay in English. And the `javadoc` tool does not run annotation processors, so it does not see the code Lombok generates: a class with `@RequiredArgsConstructor` looks like it has an undocumented default constructor (53 warnings), and doclint has no category narrower than `missing` to silence only those.

## Decision

- **What is documented:** every public and protected type, constructor, method and record component of `src/main/java`, with its main description and its `@param`, `@return` and `@throws` tags, plus a `package-info.java` per package. Tests are not documented. Comments use the ubiquitous language of `docs/dominio/glosario.md` and describe what the code does; they do not invent rules.
- **The site in Spanish:** `src/javadoc/doclet-es` holds `standard_es.properties` and `doclets_es.properties`, Spanish translations of the two resource bundles of the `jdk.javadoc` module, and `src/javadoc/jdk21-originals` the English originals of Java 21 they were translated from. `maven-javadoc-plugin` loads them with `-J--patch-module=jdk.javadoc=src/javadoc/doclet-es` and builds with `-locale es`. The installed JDK is not touched.
- **Two checks, split because of Lombok:** the javadoc build runs doclint as `all,-missing` with `failOnWarnings`, so a broken reference, a wrong tag or bad syntax fails; **completeness is Checkstyle's** (`MissingJavadocType`, `MissingJavadocMethod`, `JavadocType`, `JavadocMethod`, already part of `./mvnw verify`). Checkstyle reads the source, so it never asks for a comment on what Lombok generates. The checks are suppressed for `src/test`.
- **The CI builds the site** (`./mvnw -B javadoc:javadoc`) after `verify`.
- **`maven-javadoc-plugin`** is an Apache build plugin, not a runtime dependency; its version is managed by Spring Boot's parent.

## Alternatives

- **Free models on OpenRouter** for the comments: no cost for the main session, but rate limits, prompts that some providers may keep, an extra API key and network rule, and lower quality. Rejected by the user in favour of Haiku sub-agents.
- **Leaving the site's fixed texts in English** and only translating the title and footer: no work, but a site half in each language.
- **Post-processing the generated HTML** to replace the texts: fragile, it depends on the exact markup of each Java version and breaks silently.
- **Doclint `missing` as the completeness check**, silencing Lombok classes with `@SuppressWarnings("doclint:missing")`: it silences the whole class, methods included.
- **Delombok before javadoc:** the generated constructors would appear, still without comments, and it needs another plugin.

## Consequences

- `./mvnw verify` fails when a public or protected element has no Javadoc; a new class comes with its comments.
- The site shows no constructor for classes whose constructor Lombok generates (Spring beans injected by constructor): it is an injection detail, not API.
- A new JDK may add or rename keys in the doclet bundles: missing keys fall back to English and never break the build. The English originals are kept to diff them on upgrade.
- `CLAUDE.md` states the convention: code comments and Javadoc in Spanish, documentation in English.
