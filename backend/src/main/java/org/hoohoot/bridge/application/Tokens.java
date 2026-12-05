package org.hoohoot.bridge.application;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hoohoot.bridge.domain.TokenStore;

@ApplicationScoped
public class Tokens {

    private static final String PREFIX = "pb_";
    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Created(String id, String token) {

        @Override
        public String toString() {
            return "Created[id=" + id + "]";
        }
    }

    public record Listed(String id, String name, String createdAt, String lastUsedAt) {
    }

    private final TokenStore store;

    @Inject
    public Tokens(TokenStore store) {
        this.store = store;
    }

    public Created create(User user, String name) {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        String token = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String id = UUID.randomUUID().toString();
        store.add(id, user.uid(), user.username(), name, hash(token), Instant.now());
        return new Created(id, token);
    }

    public List<Listed> list(String uid) {
        return store.list(uid).stream()
                .map(token -> new Listed(token.id(), token.name(), Timestamps.format(token.created()),
                        token.lastUsed() == null ? null : Timestamps.format(token.lastUsed())))
                .toList();
    }

    public boolean revoke(String uid, String id) {
        return store.remove(uid, id);
    }

    public Optional<TokenStore.Owner> authenticate(String token) {
        return store.use(hash(token), Instant.now());
    }

    public void signedIn(User user) {
        store.rename(user.uid(), user.username());
    }

    private static String hash(String token) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
