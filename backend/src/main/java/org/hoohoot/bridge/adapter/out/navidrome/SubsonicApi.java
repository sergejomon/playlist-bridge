package org.hoohoot.bridge.adapter.out.navidrome;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Form;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/rest")
public interface SubsonicApi {

    @POST
    @Path("/{endpoint}")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    Response call(@PathParam("endpoint") String endpoint, Form form);
}
