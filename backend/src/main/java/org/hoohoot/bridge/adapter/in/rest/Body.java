package org.hoohoot.bridge.adapter.in.rest;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.hoohoot.bridge.application.BridgeException;

final class Body {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, true);

    private Body() {
    }

    static JsonNode read(String contentType, byte[] raw) {
        if (raw == null || raw.length == 0 || contentType == null
                || !contentType.toLowerCase(Locale.ROOT).startsWith("application/json")) {
            return JsonNodeFactory.instance.objectNode();
        }
        try {
            JsonNode body = MAPPER.readTree(raw);
            if (body != null && body.isContainerNode()) {
                return body;
            }
        } catch (IOException e) {
            throw invalid();
        }
        throw invalid();
    }

    static Optional<String> text(JsonNode body, String name) {
        return Optional.ofNullable(body.path(name).textValue());
    }

    static Optional<String> filled(JsonNode body, String name) {
        return text(body, name).filter(value -> !value.isEmpty());
    }

    static boolean isInteger(JsonNode value) {
        return value.isNumber() && value.canConvertToExactIntegral() && value.canConvertToInt();
    }

    static <T> Optional<List<T>> list(JsonNode value, java.util.function.Predicate<JsonNode> valid,
            java.util.function.Function<JsonNode, T> convert) {
        if (value.isMissingNode()) {
            return Optional.of(List.of());
        }
        if (!value.isArray()) {
            return Optional.empty();
        }
        List<T> result = new ArrayList<>();
        for (JsonNode entry : value) {
            if (!valid.test(entry)) {
                return Optional.empty();
            }
            result.add(convert.apply(entry));
        }
        return Optional.of(result);
    }

    static BridgeException refuse(String message) {
        return new BridgeException(message, 400);
    }

    private static BridgeException invalid() {
        return refuse("The request body is not valid JSON");
    }
}
