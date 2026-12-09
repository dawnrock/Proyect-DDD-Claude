package com.dawnrock.ddd.adapter.in;

import java.time.Duration;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;
import org.springframework.web.servlet.i18n.LocaleChangeInterceptor;

/**
 * Idioma de cada petición (#223, ADR 0029), el mismo para la API y la web porque comparten el
 * {@code DispatcherServlet}. Por orden: {@code ?lang=xx} (que además lo guarda en la cookie), la cookie {@code lang},
 * el mejor idioma soportado de {@code Accept-Language} y, si no, el español. Un idioma no soportado o mal formado se
 * ignora: nunca es un 400 ni un 500.
 */
@Configuration
public class LocaleConfiguration implements WebMvcConfigurer {

    /** Parámetro con el que se cambia de idioma: {@code ?lang=en}. */
    public static final String PARAM = "lang";
    /** Cookie que recuerda el idioma elegido. */
    public static final String COOKIE = "lang";

    private static final Duration COOKIE_MAX_AGE = Duration.ofDays(365);

    /**
     * El nombre del bean es el que busca el {@code DispatcherServlet}.
     *
     * @return el resolutor de idioma, con {@code Accept-Language} como respaldo cuando no hay cookie
     */
    @Bean
    public LocaleResolver localeResolver() {
        CookieLocaleResolver resolver = new SupportedCookieLocaleResolver();
        resolver.setCookieMaxAge(COOKIE_MAX_AGE);
        resolver.setCookieHttpOnly(true);
        resolver.setCookieSameSite("Lax");
        // Una cookie mal formada (la puede escribir cualquiera) se ignora en vez de dar un 500
        resolver.setRejectInvalidCookies(false);
        resolver.setDefaultLocaleFunction(request -> SupportedLocales.bestMatch(request.getHeader("Accept-Language")));
        return resolver;
    }

    /**
     * El traductor de errores de la API y de la web, con los ficheros de mensajes de la aplicación.
     *
     * @param messageSource los mensajes de la aplicación, en cada idioma soportado
     * @return el traductor de errores que usan la API y la web
     */
    @Bean
    public ErrorMessages errorMessages(MessageSource messageSource) {
        return new ErrorMessages(messageSource);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        LocaleChangeInterceptor interceptor = new LocaleChangeInterceptor();
        interceptor.setParamName(PARAM);
        interceptor.setIgnoreInvalidLocale(true);
        registry.addInterceptor(interceptor);
    }

    /**
     * Resolutor por cookie que solo admite idiomas soportados, guardados solo con el idioma ({@code en}, no
     * {@code en-GB}). Una cookie con otro valor cuenta como si no estuviera.
     */
    private static final class SupportedCookieLocaleResolver extends CookieLocaleResolver {

        SupportedCookieLocaleResolver() {
            super(COOKIE);
        }

        @Override
        protected Locale parseLocaleValue(String value) {
            Locale locale = super.parseLocaleValue(value);
            return SupportedLocales.isSupported(locale) ? Locale.of(locale.getLanguage()) : null;
        }

        @Override
        public void setLocaleContext(HttpServletRequest request, HttpServletResponse response,
                LocaleContext localeContext) {
            Locale locale = localeContext == null ? null : localeContext.getLocale();
            if (locale == null) {
                super.setLocaleContext(request, response, localeContext);
            } else if (SupportedLocales.isSupported(locale)) {
                super.setLocaleContext(request, response, () -> Locale.of(locale.getLanguage()));
            }
        }
    }
}
