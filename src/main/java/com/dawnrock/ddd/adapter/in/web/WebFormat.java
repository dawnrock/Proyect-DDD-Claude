package com.dawnrock.ddd.adapter.in.web;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Currency;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

import com.dawnrock.ddd.adapter.in.ErrorMessages;

/**
 * Formatos de la web, usables desde las plantillas como {@code ${@fmt.money(...)}}: importes en el formato del idioma
 * de la petición ({@code 1.000,00 €} en español, catalán y euskera; {@code €1,000.00} en inglés, el británico, #226),
 * importes con signo, IBAN abreviado e iniciales del titular. Solo recibe valores de las vistas de
 * {@code application}, nunca tipos del dominio.
 */
@Component("fmt")
public class WebFormat {

    private static final Locale SPANISH = Locale.of("es", "ES");
    /** El país con el que se formatea cada idioma; otro idioma se formatea en español. */
    private static final Map<String, Locale> REGIONAL = Map.of(
            "es", SPANISH,
            "en", Locale.of("en", "GB"),
            "ca", Locale.of("ca", "ES"),
            "eu", Locale.of("eu", "ES"));
    /** Fecha y hora de cada idioma: día, mes y año, salvo en euskera, que empieza por el año. */
    private static final DateTimeFormatter DAY_FIRST = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Map<String, DateTimeFormatter> DATE_TIMES = Map.of(
            "eu", DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"));
    private static final DateTimeFormatter DAY_FIRST_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Map<String, DateTimeFormatter> DATES = Map.of(
            "eu", DateTimeFormatter.ofPattern("yyyy/MM/dd"));
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final String MINUS = "−";
    private static final String NBSP = "\u00A0";
    /** Caracteres del IBAN que quedan a la vista en cada extremo al abreviarlo. */
    private static final int VISIBLE_IBAN_CHARACTERS = 4;

    private final ErrorMessages messages;
    /** Zona en la que se muestran las fechas ({@code app.display-time-zone}, Madrid por defecto, #238). */
    private final ZoneId displayZone;

    /**
     * Crea el formateador con los textos de la aplicación y la zona en la que se muestran las fechas.
     *
     * @param messages    textos de la aplicación, en el idioma de la petición
     * @param displayZone zona de presentación de las fechas
     */
    public WebFormat(ErrorMessages messages, @Value("${app.display-time-zone:Europe/Madrid}") ZoneId displayZone) {
        this.messages = messages;
        this.displayZone = displayZone;
    }

    /**
     * {@code 1000.00 EUR} → {@code 1.000,00 €} o, en inglés, {@code €1,000.00}: separadores y posición del símbolo del
     * idioma, y siempre con separador de miles, a diferencia de {@code es-ES}. El signo menos va delante de todo.
     *
     * @param amount   importe, con su signo
     * @param currency código ISO de la divisa ({@code EUR})
     * @return el importe formateado en el idioma de la petición
     */
    public String money(BigDecimal amount, String currency) {
        Locale regional = regional();
        String number = number(amount.abs(), currency, regional);
        String symbol = Currency.getInstance(currency).getSymbol(regional);
        String formatted = symbolFirst(regional) ? symbol + separatorAfter(symbol) + number : number + " " + symbol;
        return amount.signum() < 0 ? MINUS + formatted : formatted;
    }

    /**
     * Importe de un movimiento: {@code +25,00 €} si suma al saldo, {@code −25,00 €} si resta. Quien llama decide si
     * suma ({@code credit}); la plantilla lo deduce del tipo (solo hay ingresos y retiradas) y no lo usa con rechazados.
     *
     * @param amount   importe del movimiento; se formatea en valor absoluto
     * @param currency código ISO de la divisa ({@code EUR})
     * @param credit   {@code true} si el movimiento suma al saldo; {@code false} si lo resta
     * @return el importe con su signo, en el formato del idioma de la petición
     */
    public String signedMoney(BigDecimal amount, String currency, boolean credit) {
        return (credit ? "+" : MINUS) + money(amount.abs(), currency);
    }

    /**
     * Fecha y hora de un movimiento en el formato del idioma ({@code 07/03/2026 09:05}; en euskera,
     * {@code 2026/03/07 09:05}), en la zona de presentación (hora de Madrid, con su horario de verano, #238), no en la
     * del servidor.
     *
     * @param instant instante del movimiento
     * @return fecha y hora en la zona de presentación y en el formato del idioma
     */
    public String dateTime(Instant instant) {
        String language = LocaleContextHolder.getLocale().getLanguage();
        return DATE_TIMES.getOrDefault(language, DAY_FIRST).format(instant.atZone(displayZone));
    }

    /**
     * Día de un tipo de cambio en el formato del idioma ({@code 05/12/2026}; en euskera, {@code 2026/12/05}).
     *
     * @param date día del tipo de cambio
     * @return el día formateado en el idioma de la petición
     */
    public String date(LocalDate date) {
        String language = LocaleContextHolder.getLocale().getLanguage();
        return DATES.getOrDefault(language, DAY_FIRST_DATE).format(date);
    }

    /**
     * Hora con segundos ({@code 10:00:30}) en la zona de presentación (#238): la caducidad de una cotización.
     *
     * @param instant instante a mostrar
     * @return hora, minutos y segundos en la zona de presentación
     */
    public String time(Instant instant) {
        return TIME.format(instant.atZone(displayZone));
    }

    /**
     * Tipo de cambio con al menos dos decimales y hasta ocho ({@code 1,16415}), con los separadores del idioma. No
     * redondea los ocho decimales que ya trae el tipo aplicado.
     *
     * @param rate tipo de cambio, con hasta ocho decimales
     * @return el tipo formateado en el idioma de la petición
     */
    public String rate(BigDecimal rate) {
        DecimalFormat format = new DecimalFormat("#,##0.00######", DecimalFormatSymbols.getInstance(regional()));
        format.setRoundingMode(RoundingMode.HALF_DOWN);
        return format.format(rate);
    }

    /**
     * Una fracción como porcentaje en el formato del idioma: {@code 0.005} → {@code 0,5 %} (hasta dos decimales).
     *
     * @param fraction fracción a convertir en porcentaje
     * @return el porcentaje formateado en el idioma de la petición
     */
    public String percent(BigDecimal fraction) {
        NumberFormat format = NumberFormat.getPercentInstance(regional());
        format.setMaximumFractionDigits(2);
        return format.format(fraction);
    }

    /**
     * {@code ES7921000813610123456789} → {@code ES79 •••• 6789}, con espacios de no separación (U+00A0) para que
     * no se parta entre líneas.
     *
     * @param accountNumber IBAN completo de la cuenta
     * @return el IBAN con el centro oculto, o el valor original si es demasiado corto para ocultarlo
     */
    public String maskedIban(String accountNumber) {
        if (accountNumber.length() < 2 * VISIBLE_IBAN_CHARACTERS) {
            return accountNumber;
        }
        return accountNumber.substring(0, VISIBLE_IBAN_CHARACTERS) + NBSP + "••••" + NBSP
                + accountNumber.substring(accountNumber.length() - VISIBLE_IBAN_CHARACTERS);
    }

    /**
     * Etiqueta del segmento en el idioma de la petición ({@code segment.<CODE>}, #225); si el código es desconocido se
     * muestra tal cual. Único sitio de la web.
     *
     * @param segment código del segmento, por ejemplo {@code RETAIL}
     * @return la etiqueta del segmento en el idioma de la petición
     */
    public String segment(String segment) {
        return messages.textOrElse("segment." + segment, segment);
    }

    /**
     * Iniciales de las dos primeras palabras del titular: {@code Grace Hopper} → {@code GH}.
     *
     * @param holderName nombre completo del titular
     * @return las iniciales en mayúsculas, según el idioma de la petición
     */
    public String initials(String holderName) {
        return Arrays.stream(holderName.strip().split("\\s+"))
                .limit(2)
                .map(word -> word.substring(0, 1).toUpperCase(regional()))
                .collect(Collectors.joining());
    }

    /** El país con el que se formatea el idioma de la petición. */
    private static Locale regional() {
        return regional(LocaleContextHolder.getLocale().getLanguage());
    }

    /** El país con el que se formatea un idioma; visible para el test que exige uno por idioma soportado. */
    static Locale regional(String language) {
        return REGIONAL.getOrDefault(language, SPANISH);
    }

    private static String number(BigDecimal amount, String currency, Locale regional) {
        int digits = Currency.getInstance(currency).getDefaultFractionDigits();
        DecimalFormat format = new DecimalFormat("#,##0" + (digits > 0 ? "." + "0".repeat(digits) : ""),
                DecimalFormatSymbols.getInstance(regional));
        return format.format(amount);
    }

    /** Tras un símbolo de letras ({@code CHF}) va un espacio sin ruptura; tras uno gráfico ({@code €}), nada. */
    private static String separatorAfter(String symbol) {
        return Character.isLetter(symbol.charAt(symbol.length() - 1)) ? NBSP : "";
    }

    /** Si el idioma escribe el símbolo de la divisa delante del número ({@code €1.00}), según su formato de moneda. */
    private static boolean symbolFirst(Locale regional) {
        return NumberFormat.getCurrencyInstance(regional) instanceof DecimalFormat format
                && !format.getPositivePrefix().isEmpty();
    }
}
