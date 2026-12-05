package org.hoohoot.bridge.adapter.out.persistence;

import io.quarkus.logging.Log;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.hoohoot.bridge.domain.TokenStore;

@ApplicationScoped
public class PostgresTokenStore implements TokenStore {

    private static final String UNREADABLE = "The access tokens could not be read";
    private static final String UNSAVED = "The database did not accept the change";

    @Override
    public void add(String id, String uid, String username, String name, String hash, Instant created) {
        transaction(UNSAVED, () -> {
            TokenRow row = new TokenRow();
            row.id = id;
            row.uid = uid;
            row.username = username;
            row.name = name;
            row.hash = hash;
            row.created = created;
            row.persist();
            return null;
        });
    }

    @Override
    public List<Token> list(String uid) {
        return transaction(UNREADABLE, () -> TokenRow.<TokenRow>list("uid = ?1 order by created, id", uid)
                .stream()
                .map(row -> new Token(row.id, row.name, row.created, row.lastUsed))
                .toList());
    }

    @Override
    public boolean remove(String uid, String id) {
        return transaction(UNSAVED, () -> TokenRow.delete("uid = ?1 and id = ?2", uid, id) > 0);
    }

    @Override
    public Optional<Owner> use(String hash, Instant at) {
        return transaction(UNREADABLE, () -> {
            if (TokenRow.update("lastUsed = ?1 where hash = ?2", at, hash) == 0) {
                return Optional.<Owner>empty();
            }
            return TokenRow.<TokenRow>find("hash", hash)
                    .firstResultOptional()
                    .map(row -> new Owner(row.id, row.uid, row.username));
        });
    }

    @Override
    public void rename(String uid, String username) {
        transaction(UNSAVED,
                () -> TokenRow.update("username = ?1 where uid = ?2 and username <> ?1", username, uid));
    }

    private static <T> T transaction(String failure, Supplier<T> work) {
        try {
            return QuarkusTransaction.requiringNew().call(work::get);
        } catch (RuntimeException e) {
            Log.error(failure, e);
            throw new IllegalStateException(failure, e);
        }
    }
}
