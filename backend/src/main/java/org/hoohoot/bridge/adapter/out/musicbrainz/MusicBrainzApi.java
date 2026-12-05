package org.hoohoot.bridge.adapter.out.musicbrainz;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

@Path("")
public interface MusicBrainzApi {

    @GET
    @Path("/recording")
    Response recordings(
            @HeaderParam("User-Agent") String agent,
            @HeaderParam("Accept") String accept,
            @QueryParam("query") String query,
            @QueryParam("limit") int limit,
            @QueryParam("offset") int offset,
            @QueryParam("fmt") String format);

    @GET
    @Path("/release-group")
    Response releaseGroups(
            @HeaderParam("User-Agent") String agent,
            @HeaderParam("Accept") String accept,
            @QueryParam("query") String query,
            @QueryParam("limit") int limit,
            @QueryParam("fmt") String format);

    @GET
    @Path("/release-group")
    Response releaseGroupsOfArtist(
            @HeaderParam("User-Agent") String agent,
            @HeaderParam("Accept") String accept,
            @QueryParam("artist") String artistId,
            @QueryParam("inc") String include,
            @QueryParam("limit") int limit,
            @QueryParam("offset") int offset,
            @QueryParam("fmt") String format);

    @GET
    @Path("/release-group/{id}")
    Response releaseGroup(
            @HeaderParam("User-Agent") String agent,
            @HeaderParam("Accept") String accept,
            @PathParam("id") String id,
            @QueryParam("inc") String include,
            @QueryParam("fmt") String format);

    @GET
    @Path("/artist")
    Response artists(
            @HeaderParam("User-Agent") String agent,
            @HeaderParam("Accept") String accept,
            @QueryParam("query") String query,
            @QueryParam("limit") int limit,
            @QueryParam("fmt") String format);

    @GET
    @Path("/release")
    Response releases(
            @HeaderParam("User-Agent") String agent,
            @HeaderParam("Accept") String accept,
            @QueryParam("release-group") String releaseGroupId,
            @QueryParam("inc") String include,
            @QueryParam("limit") int limit,
            @QueryParam("fmt") String format);

    @GET
    @Path("/release/{id}")
    Response release(
            @HeaderParam("User-Agent") String agent,
            @HeaderParam("Accept") String accept,
            @PathParam("id") String id,
            @QueryParam("inc") String include,
            @QueryParam("fmt") String format);
}
