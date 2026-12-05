package org.hoohoot.bridge.adapter.in.rest;

import io.quarkus.logging.Log;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.core.MultiMap;
import io.vertx.core.http.HttpServerRequest;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ResourceInfo;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.hoohoot.bridge.adapter.config.BridgeSettings;
import org.hoohoot.bridge.application.BridgeException;
import org.hoohoot.bridge.application.BridgeService;
import org.hoohoot.bridge.application.PlaylistAddress;
import org.hoohoot.bridge.application.Tokens;
import org.hoohoot.bridge.application.User;
import org.hoohoot.bridge.domain.SpotifyLogin;
import org.hoohoot.bridge.domain.TokenStore;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

public class RequestFilters {

    private static final String UID_HEADER = "x-authentik-uid";
    private static final String USERNAME_HEADER = "x-authentik-username";
    private static final String PLAYLIST_HEADER = "X-Playlist-Id";

    @Inject
    BridgeSettings settings;

    @Inject
    CurrentUser current;

    @Inject
    CurrentVertxRequest vertx;

    @Inject
    Tokens tokens;

    @ServerRequestFilter(priority = Priorities.AUTHENTICATION)
    public void identify(ResourceInfo resource) {
        try {
            signIn();
        } catch (BridgeException e) {
            throw e;
        } catch (RuntimeException e) {
            if (!isSpotifyCallback(resource)) {
                throw e;
            }
            Log.warn("The Spotify login could not be completed: " + e.getClass().getName());
            throw new WebApplicationException(SpotifyResource.redirect(SpotifyLogin.Outcome.FAILED));
        }
    }

    private void signIn() {
        HttpServerRequest request = vertx.getCurrent().request();
        if (Bearer.isPresented(request.headers())) {
            TokenStore.Owner owner = Bearer.token(request.headers())
                    .flatMap(tokens::authenticate)
                    .orElseThrow(RequestFilters::notSignedIn);
            current.signIn(new User(owner.uid(), owner.username()), owner.tokenId());
            return;
        }
        User user = identity(request).orElseThrow(RequestFilters::notSignedIn);
        tokens.signedIn(user);
        current.signIn(user, null);
    }

    @BrowserOnly
    @ServerRequestFilter(priority = Priorities.AUTHORIZATION)
    public void browserOnly() {
        if (current.tokenId().isPresent()) {
            throw new BridgeException("Forbidden", 403);
        }
    }

    @ServerRequestFilter(priority = Priorities.USER)
    public void samePlaylist(ContainerRequestContext context, ResourceInfo resource) {
        String expected = context.getHeaderString(PLAYLIST_HEADER);
        if (expected == null || isSpotifyCallback(resource)) {
            return;
        }
        if (!current.bridge().has(expected)) {
            throw BridgeService.unknownPlaylist();
        }
        current.address(new PlaylistAddress(expected));
    }

    private static boolean isSpotifyCallback(ResourceInfo resource) {
        return resource.getResourceMethod().isAnnotationPresent(SpotifyCallback.class);
    }

    private static BridgeException notSignedIn() {
        return new BridgeException("Not signed in", 401);
    }

    private Optional<User> identity(HttpServerRequest request) {
        InetAddress peer;
        try {
            peer = InetAddress.ofLiteral(request.remoteAddress().hostAddress());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        Optional<User> signedIn = settings.trusts(peer) ? fromHeaders(request.headers()) : Optional.empty();
        return signedIn.or(() -> Optional.ofNullable(settings.devUser())
                .filter(name -> peer.isLoopbackAddress())
                .map(name -> new User(name, name)));
    }

    private static Optional<User> fromHeaders(MultiMap headers) {
        Optional<String> uid = single(headers, UID_HEADER).filter(BridgeSettings::isSafeId);
        Optional<String> username = single(headers, USERNAME_HEADER).filter(name -> !name.isEmpty());
        return uid.flatMap(id -> username.map(name -> new User(id, name)));
    }

    private static Optional<String> single(MultiMap headers, String name) {
        List<String> values = headers.getAll(name);
        if (values.size() != 1) {
            return Optional.empty();
        }
        try {
            return Optional.of(StandardCharsets.UTF_8.newDecoder()
                    .decode(ByteBuffer.wrap(values.getFirst().getBytes(StandardCharsets.ISO_8859_1)))
                    .toString());
        } catch (CharacterCodingException e) {
            return Optional.empty();
        }
    }
}
