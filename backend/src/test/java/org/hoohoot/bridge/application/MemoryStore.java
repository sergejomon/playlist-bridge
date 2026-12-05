package org.hoohoot.bridge.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.hoohoot.bridge.domain.PlaylistLink;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.ProgressStore;

final class MemoryStore implements ProgressStore {

    final Map<String, PlaylistSession> sessions = new LinkedHashMap<>();
    List<PlaylistLink> links = new ArrayList<>();
    final List<List<PlaylistLink>> savedLinks = new ArrayList<>();
    String activePlaylistId;
    Consumer<PlaylistSession> beforeSave = session -> {
    };

    MemoryStore(PlaylistSession... initial) {
        for (PlaylistSession session : initial) {
            sessions.put(session.spotifyPlaylistId(), session);
            activePlaylistId = session.spotifyPlaylistId();
        }
    }

    static PlaylistSession reloaded(PlaylistSession session) {
        ObjectMapper mapper = new ObjectMapper();
        try {
            return mapper.readValue(mapper.writeValueAsString(session), PlaylistSession.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public synchronized Stored load() {
        return new Stored(List.copyOf(sessions.values()), activePlaylistId, List.copyOf(links));
    }

    @Override
    public synchronized void save(PlaylistSession session, List<PlaylistLink> saved) {
        beforeSave.accept(session);
        sessions.put(session.spotifyPlaylistId(), reloaded(session));
        links = List.copyOf(saved);
        savedLinks.add(links);
    }

    @Override
    public synchronized void saveActivePlaylist(String spotifyPlaylistId) {
        activePlaylistId = spotifyPlaylistId;
    }

    @Override
    public synchronized void removeSession(String spotifyPlaylistId) {
        sessions.remove(spotifyPlaylistId);
    }
}
