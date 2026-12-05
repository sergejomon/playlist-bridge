package org.hoohoot.bridge.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

public final class SpotifyLogin {

    private static final Duration LIFETIME = Duration.ofMinutes(10);
    private static final int NONCE_BYTES = 32;
    private static final Pattern SECONDS = Pattern.compile("\\d{1,9}");
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Start(String url, String state) {
    }

    public enum Outcome {
        CONNECTED, CONNECTED_FOR_APP, FAILED
    }

    private record Pending(String nonce, SpotifyClient spotify, Instant expires, boolean forApp) {
    }

    private final String callbackBase;
    private final InstantSource clock;
    private Pending pending;

    public SpotifyLogin(String publicUrl) {
        this(publicUrl, InstantSource.system());
    }

    public SpotifyLogin(String publicUrl, InstantSource clock) {
        this.callbackBase = publicUrl.replaceAll("/+$", "") + "/api/spotify/callback/";
        this.clock = clock;
    }

    public synchronized Start begin(SpotifyClient spotify, boolean forApp) {
        byte[] bytes = new byte[NONCE_BYTES];
        RANDOM.nextBytes(bytes);
        String nonce = HexFormat.of().formatHex(bytes);
        String state = callbackBase + nonce + "/oauth.html";
        pending = new Pending(nonce, spotify, clock.instant().plus(LIFETIME), forApp);
        return new Start(spotify.getAuthUrl(state), state);
    }

    public synchronized Outcome complete(String nonce, Map<String, List<String>> query) {
        Optional<Pending> login = consume(nonce);
        if (login.isEmpty() || query.containsKey("error")) {
            return Outcome.FAILED;
        }
        Optional<String> token = single(query, "access_token");
        long seconds = single(query, "expires_in")
                .filter(value -> SECONDS.matcher(value).matches())
                .map(Long::parseLong)
                .orElse(0L);
        if (token.isEmpty() || seconds <= 0) {
            return Outcome.FAILED;
        }
        login.get().spotify().connect(token.get(), Duration.ofSeconds(seconds));
        return login.get().forApp() ? Outcome.CONNECTED_FOR_APP : Outcome.CONNECTED;
    }

    public synchronized void clear() {
        pending = null;
    }

    private Optional<Pending> consume(String nonce) {
        Pending current = pending;
        if (current == null) {
            return Optional.empty();
        }
        if (!clock.instant().isBefore(current.expires())) {
            pending = null;
            return Optional.empty();
        }
        if (nonce == null || !MessageDigest.isEqual(
                current.nonce().getBytes(StandardCharsets.UTF_8), nonce.getBytes(StandardCharsets.UTF_8))) {
            return Optional.empty();
        }
        pending = null;
        return Optional.of(current);
    }

    private static Optional<String> single(Map<String, List<String>> query, String name) {
        List<String> values = query.getOrDefault(name, List.of());
        return values.size() == 1 ? Optional.of(values.getFirst()).filter(value -> !value.isEmpty()) : Optional.empty();
    }
}
