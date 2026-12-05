package org.hoohoot.bridge.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

final class Api {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    record Reply(int status, String text, HttpHeaders headers) {

        JsonNode body() {
            try {
                return MAPPER.readTree(text);
            } catch (JsonProcessingException e) {
                throw new UncheckedIOException(e);
            }
        }

        String header(String name) {
            return headers.firstValue(name).orElse(null);
        }
    }

    final URI base;
    private final Map<String, String> defaults;

    private Api(URI base, Map<String, String> defaults) {
        this.base = base;
        this.defaults = defaults;
    }

    static Api signedIn(URI base) {
        return new Api(base, Map.of()).with("Host", "bridge.test").as("uid-1", "listener");
    }

    static Api anonymous(URI base) {
        return new Api(base, Map.of());
    }

    Api as(String uid, String username) {
        return with("x-authentik-uid", uid).with("x-authentik-username", username);
    }

    Api with(String name, String value) {
        Map<String, String> headers = new LinkedHashMap<>(defaults);
        headers.put(name, value);
        return new Api(base, headers);
    }

    Api bearer(String token) {
        return with("Authorization", "Bearer " + token);
    }

    Reply delete(String path) {
        return send("DELETE", path, null);
    }

    Reply options(String path) {
        return send("OPTIONS", path, null);
    }

    Reply get(String path) {
        return send("GET", path, null);
    }

    Reply post(String path) {
        return send("POST", path, null);
    }

    Reply post(String path, Object body) {
        try {
            return send("POST", path, body instanceof String text ? text : MAPPER.writeValueAsString(body));
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Reply send(String method, String path, String body) {
        HttpRequest.Builder request = HttpRequest.newBuilder(base.resolve(path))
                .timeout(Duration.ofSeconds(30))
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        defaults.forEach(request::header);
        try {
            HttpResponse<String> response = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
            return new Reply(response.statusCode(), response.body(), response.headers());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
