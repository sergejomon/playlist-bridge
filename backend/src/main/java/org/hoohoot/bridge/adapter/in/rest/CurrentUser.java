package org.hoohoot.bridge.adapter.in.rest;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import org.hoohoot.bridge.application.Account;
import org.hoohoot.bridge.application.Accounts;
import org.hoohoot.bridge.application.BridgeException;
import org.hoohoot.bridge.application.BridgeService;
import org.hoohoot.bridge.application.PlaylistAddress;
import org.hoohoot.bridge.application.User;

@RequestScoped
public class CurrentUser {

    @Inject
    Accounts accounts;

    private User user;
    private Account.Current current;
    private String tokenId;
    private PlaylistAddress address = PlaylistAddress.ACTIVE;

    void signIn(User signedIn, String token) {
        user = signedIn;
        tokenId = token;
    }

    void address(PlaylistAddress addressed) {
        address = addressed;
    }

    PlaylistAddress address() {
        return address;
    }

    Optional<String> tokenId() {
        return Optional.ofNullable(tokenId);
    }

    String uid() {
        return user().uid();
    }

    String username() {
        return user().username();
    }

    Account account() {
        return accounts.of(user());
    }

    Account.Current current() {
        if (current == null) {
            current = account().current(username());
        }
        return current;
    }

    BridgeService bridge() {
        return current().bridge();
    }

    User user() {
        if (user == null) {
            throw new BridgeException("Not signed in", 401);
        }
        return user;
    }
}
