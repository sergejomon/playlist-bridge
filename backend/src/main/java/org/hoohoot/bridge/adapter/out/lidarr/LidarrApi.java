package org.hoohoot.bridge.adapter.out.lidarr;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.rest.client.reactive.Url;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("")
public interface LidarrApi {

    @GET
    Response get(@Url String url, @HeaderParam("X-Api-Key") String apiKey);

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    Response post(@Url String url, @HeaderParam("X-Api-Key") String apiKey, JsonNode body);

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    Response put(@Url String url, @HeaderParam("X-Api-Key") String apiKey, JsonNode body);
}
