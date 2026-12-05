package org.hoohoot.bridge.adapter.in.rest;

import io.vertx.core.MultiMap;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Bearer {

    private static final String HEADER = "Authorization";
    private static final Pattern VALUE = Pattern.compile("(?i)bearer(?:\\s+(.*))?");

    private Bearer() {
    }

    static boolean isPresented(MultiMap headers) {
        return headers.getAll(HEADER).stream().anyMatch(value -> VALUE.matcher(value.strip()).matches());
    }

    static Optional<String> token(MultiMap headers) {
        List<String> values = headers.getAll(HEADER);
        if (values.size() != 1) {
            return Optional.empty();
        }
        Matcher value = VALUE.matcher(values.getFirst().strip());
        return value.matches() ? Optional.ofNullable(value.group(1)).filter(token -> !token.isEmpty()) : Optional.empty();
    }
}
