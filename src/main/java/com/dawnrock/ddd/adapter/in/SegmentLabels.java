package com.dawnrock.ddd.adapter.in;

/**
 * Nombre en español de un segmento de cliente para los adaptadores de entrada (web y línea de comandos). Las vistas de
 * {@code application} traen el código ({@code RETAIL}, {@code HIGH_NET_WORTH}); un código desconocido se muestra tal
 * cual. Vive en la raíz de {@code adapter.in} para que los adaptadores lo compartan sin conocerse (#77).
 */
public final class SegmentLabels {

    private SegmentLabels() {
    }

    /**
     * Traduce el código de un segmento de cliente a su nombre en español.
     *
     * @param segment código del segmento, como {@code RETAIL} o {@code HIGH_NET_WORTH}
     * @return el nombre en español, o {@code segment} tal cual si no lo conoce
     */
    public static String of(String segment) {
        return switch (segment) {
            case "RETAIL" -> "Minorista";
            case "HIGH_NET_WORTH" -> "Alto patrimonio";
            default -> segment;
        };
    }
}
