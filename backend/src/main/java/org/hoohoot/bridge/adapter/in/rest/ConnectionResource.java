package org.hoohoot.bridge.adapter.in.rest;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.Optional;
import org.hoohoot.bridge.adapter.config.BridgeSettings;
import org.hoohoot.bridge.application.Account;
import org.hoohoot.bridge.application.BridgeException;
import org.hoohoot.bridge.domain.PlaylistSession;

@Path("/")
@Produces(MediaType.APPLICATION_JSON)
public class ConnectionResource {

    private static final String SERVER_SETTINGS = "Settings are set on the server";

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Status(
            boolean configured,
            boolean demo,
            boolean hasSession,
            boolean hasLidarr,
            boolean hasNavidrome,
            boolean hasSpotify,
            boolean spotifyConnected,
            boolean connected,
            boolean canLeaveDemo,
            boolean demoAvailable,
            String playlistName,
            String username,
            String apiUrl) {
    }

    @Inject
    CurrentUser user;

    @Inject
    BridgeSettings settings;

    @GET
    @Path("/status")
    public Status status() {
        Account.Current current = user.current();
        Optional<PlaylistSession> session = current.bridge().getSession();
        boolean real = !current.demo();
        String apiUrl = user.tokenId().isEmpty() && settings.apiUrl() != null ? settings.apiUrl().toString() : null;
        return new Status(real, current.demo(), session.isPresent(), real, real, real,
                current.spotify().isConnected(), true, current.demo(), user.account().demoAvailable(),
                session.map(PlaylistSession::spotifyPlaylistName).orElse(null), user.username(), apiUrl);
    }

    @POST
    @BrowserOnly
    @Path("/connect")
    public Ok connect(@HeaderParam("Content-Type") String type, byte[] raw) {
        JsonNode demo = Body.read(type, raw).path("demo");
        if (!demo.isBoolean() || !demo.booleanValue()) {
            throw new BridgeException(SERVER_SETTINGS, 409);
        }
        user.account().enterDemo(user.username());
        return Ok.DONE;
    }

    @GET
    @BrowserOnly
    @Path("/settings")
    public SettingsView settings() {
        return SettingsView.of(settings, user.username());
    }

    @POST
    @BrowserOnly
    @Path("/settings")
    public Ok save() {
        throw new BridgeException(SERVER_SETTINGS, 409);
    }

    @POST
    @BrowserOnly
    @Path("/leave-demo")
    public Ok leaveDemo() {
        user.account().leaveDemo();
        return Ok.DONE;
    }
}
