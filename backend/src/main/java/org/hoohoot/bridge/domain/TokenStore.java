package org.hoohoot.bridge.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TokenStore {

    record Token(String id, String name, Instant created, Instant lastUsed) {
    }

    record Owner(String tokenId, String uid, String username) {
    }

    void add(String id, String uid, String username, String name, String hash, Instant created);

    List<Token> list(String uid);

    boolean remove(String uid, String id);

    Optional<Owner> use(String hash, Instant at);

    void rename(String uid, String username);
}
