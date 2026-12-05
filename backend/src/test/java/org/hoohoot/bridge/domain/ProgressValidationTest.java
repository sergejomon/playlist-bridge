package org.hoohoot.bridge.domain;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProgressValidationTest {

    private static final String SESSION = """
            {"spotifyPlaylistId":"pl","spotifyPlaylistName":"List","tracks":[],"matches":[],"albumGroups":[],"albumRequests":[]}""";

    private static SavedProgress read(String json) throws JsonProcessingException {
        return new ObjectMapper().readValue(json, SavedProgress.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"session\":" + SESSION + "}",
            "{\"playlistLinks\":[{\"navidromeUrl\":\"u\",\"username\":\"n\",\"spotifyPlaylistId\":\"pl\"}]}",
    })
    void acceptsCompleteProgress(String json) {
        assertDoesNotThrow(() -> ProgressValidation.progress(read(json)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"session\":{\"spotifyPlaylistId\":\"pl\"}}",
            "{\"otherSessions\":[null]}",
            "{\"playlistLinks\":[{\"navidromeUrl\":\"u\",\"username\":\"n\"}]}",
            "{\"playlistLinks\":[{\"navidromeUrl\":\"u\",\"username\":\"n\",\"spotifyPlaylistId\":\"pl\",\"syncedSongIds\":[null]}]}",
            "{\"playlistLinks\":[{\"navidromeUrl\":\"u\",\"username\":\"n\",\"spotifyPlaylistId\":\"pl\",\"pending\":{\"state\":\"writing\"}}]}",
    })
    void refusesIncompleteProgress(String json) {
        assertThrows(IllegalArgumentException.class, () -> ProgressValidation.progress(read(json)));
    }
}
