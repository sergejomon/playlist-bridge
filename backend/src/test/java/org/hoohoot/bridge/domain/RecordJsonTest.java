package org.hoohoot.bridge.domain;

import static org.hoohoot.bridge.domain.Fixtures.track;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class RecordJsonTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void usesTheTypeScriptNamesAndOmitsAbsentFields() throws JsonProcessingException {
        TrackMatch match = new TrackMatch(0, track().build(), null, TrackMatch.Confidence.NONE, null, null, null, null);

        assertEquals(mapper.readTree("""
                {"position":0,"confidence":"none","spotifyTrack":{"id":"sp-1","name":"Song","artists":["Artist"],
                "album":"Album","albumId":"sa-1","durationMs":200000,"trackNumber":1,"discNumber":1}}
                """), mapper.readTree(mapper.writeValueAsString(match)));
    }

    @Test
    void readsAndWritesTheTypeScriptEnumValues() throws JsonProcessingException {
        assertEquals("\"title-album\"", mapper.writeValueAsString(TrackMatch.MatchMethod.TITLE_ALBUM));
        assertEquals("\"waiting_for_lidarr\"", mapper.writeValueAsString(AlbumRequestStatus.WAITING_FOR_LIDARR));
        assertEquals(SyncApproval.REMOVE_MANUAL, mapper.readValue("\"removeManual\"", SyncApproval.class));
    }
}
