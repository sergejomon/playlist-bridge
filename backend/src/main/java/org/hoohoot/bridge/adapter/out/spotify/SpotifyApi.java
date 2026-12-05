package org.hoohoot.bridge.adapter.out.spotify;

import io.quarkus.rest.client.reactive.Url;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Response;

@Path("")
public interface SpotifyApi {

    @GET
    Response get(@Url String url, @HeaderParam("Authorization") String authorization);
}
