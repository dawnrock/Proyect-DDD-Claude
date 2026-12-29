package com.dawnrock.ddd.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.tomcat.autoconfigure.TomcatServerProperties;
import org.springframework.util.unit.DataSize;

/**
 * El tamaño de un POST de formulario está acotado (#307, amenaza W20): el binding parsea el importe con
 * {@code new BigDecimal(texto)}, que es cuadrático, así que sin tope un formulario de 2 MB de cifras ocuparía un hilo
 * decenas de segundos antes de validarse. {@code @WebMvcTest} usa un servlet simulado y no aplica el conector real, por
 * eso aquí se comprueba el valor enlazado en la configuración.
 */
@SpringBootTest
class FormPostSizeLimitTests {

    @Autowired
    private TomcatServerProperties tomcat;

    @Test
    @DisplayName("El tamaño de un POST de formulario está acotado a 64 KB para que no se parsee un importe gigante")
    void theFormPostSizeIsCappedToStopHugeAmountParsing() {
        assertThat(tomcat.getMaxHttpFormPostSize()).isEqualTo(DataSize.ofKilobytes(64));
    }
}
