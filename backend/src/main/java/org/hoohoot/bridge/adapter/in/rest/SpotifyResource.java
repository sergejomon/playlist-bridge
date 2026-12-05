package org.hoohoot.bridge.adapter.in.rest;

import io.quarkus.logging.Log;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.hoohoot.bridge.domain.SpotifyLogin;

@Path("/spotify")
public class SpotifyResource {

    private static final String CONNECTED = "/";
    private static final String CONNECTED_FOR_APP = "/spotify-connected";
    private static final String FAILED = "/spotify-failed";

    @Inject
    CurrentUser user;

    @GET
    @Path("/auth-url")
    @Produces(MediaType.APPLICATION_JSON)
    public SpotifyLogin.Start authUrl() {
        return user.account().beginLogin(user.tokenId().isPresent());
    }

    @GET
    @BrowserOnly
    @SpotifyCallback
    @Path("/callback/{nonce}/oauth.html")
    public Response callback(@PathParam("nonce") String nonce, @Context UriInfo uri) {
        SpotifyLogin.Outcome outcome = SpotifyLogin.Outcome.FAILED;
        try {
            outcome = user.account().completeLogin(nonce, uri.getQueryParameters());
        } catch (RuntimeException e) {
            Log.warn("The Spotify login could not be completed: " + e.getClass().getName());
        }
        return redirect(outcome);
    }

    static Response redirect(SpotifyLogin.Outcome outcome) {
        return Response.status(302)
                .header("Location", switch (outcome) {
                    case CONNECTED -> CONNECTED;
                    case CONNECTED_FOR_APP -> CONNECTED_FOR_APP;
                    case FAILED -> FAILED;
                })
                .header("Cache-Control", "no-store")
                .header("Referrer-Policy", "no-referrer")
                .build();
    }
}
