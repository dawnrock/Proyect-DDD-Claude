package com.dawnrock.ddd.adapter.in.rest;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/**
 * Un campo de texto libre que solo acepta una cadena JSON (#260). Jackson convierte por defecto un booleano o un número en
 * texto ({@code false} → {@code "false"}), y en un campo sin patrón, como el motivo de un asiento, eso aceptaría un cuerpo
 * que el contrato rechaza (tipo {@code string}). Cualquier otro token es un cuerpo mal formado: 400.
 */
final class TextOnlyDeserializer extends StdDeserializer<String> {

    TextOnlyDeserializer() {
        super(String.class);
    }

    @Override
    public String deserialize(JsonParser parser, DeserializationContext context) {
        if (parser.currentToken() == JsonToken.VALUE_STRING) {
            return parser.getString();
        }
        return (String) context.handleUnexpectedToken(String.class, parser);
    }
}
