package org.hoohoot.bridge.adapter.out.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.logging.Log;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.function.Supplier;
import org.hoohoot.bridge.domain.PlaylistLink;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.ProgressStore;
import org.hoohoot.bridge.domain.ProgressStores;
import org.hoohoot.bridge.domain.ProgressValidation;

@ApplicationScoped
public class PostgresProgressStores implements ProgressStores {

    private static final String UNREADABLE = "Saved progress could not be read";
    private static final String UNSAVED = "The database did not accept the change";
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Override
    public ProgressStore forUser(String uid) {
        return new UserStore(uid);
    }

    private static final class UserStore implements ProgressStore {

        private final String uid;

        UserStore(String uid) {
            this.uid = uid;
        }

        @Override
        public Stored load() {
            return transaction(UNREADABLE, () -> {
                List<PlaylistSession> sessions = SessionRow.<SessionRow>list("key.uid = ?1 order by added", uid)
                        .stream()
                        .map(row -> ProgressValidation.session(read(row.session, PlaylistSession.class)))
                        .toList();
                List<PlaylistLink> links = LinkRow.<LinkRow>list("key.uid = ?1 order by key.position", uid)
                        .stream()
                        .map(row -> ProgressValidation.link(read(row.link, PlaylistLink.class)))
                        .toList();
                ActiveRow active = ActiveRow.findById(uid);
                return new Stored(sessions, active == null ? null : active.spotifyPlaylistId, links);
            });
        }

        @Override
        public void save(PlaylistSession session, List<PlaylistLink> links) {
            transaction(UNSAVED, () -> {
                SessionKey key = new SessionKey(uid, session.spotifyPlaylistId());
                SessionRow row = SessionRow.findById(key);
                if (row == null) {
                    row = new SessionRow();
                    row.key = key;
                    row.session = write(session);
                    row.persist();
                } else {
                    row.session = write(session);
                }
                LinkRow.delete("key.uid", uid);
                for (int position = 0; position < links.size(); position++) {
                    LinkRow link = new LinkRow();
                    link.key = new LinkKey(uid, position);
                    link.link = write(links.get(position));
                    link.persist();
                }
                return null;
            });
        }

        @Override
        public void saveActivePlaylist(String spotifyPlaylistId) {
            transaction(UNSAVED, () -> {
                ActiveRow row = ActiveRow.findById(uid);
                if (row == null) {
                    row = new ActiveRow();
                    row.uid = uid;
                    row.spotifyPlaylistId = spotifyPlaylistId;
                    row.persist();
                } else {
                    row.spotifyPlaylistId = spotifyPlaylistId;
                }
                return null;
            });
        }

        @Override
        public void removeSession(String spotifyPlaylistId) {
            transaction(UNSAVED, () -> SessionRow.deleteById(new SessionKey(uid, spotifyPlaylistId)));
        }

        private static <T> T transaction(String failure, Supplier<T> work) {
            try {
                return QuarkusTransaction.requiringNew().call(work::get);
            } catch (RuntimeException e) {
                Log.error(failure, e);
                throw new IllegalStateException(failure, e);
            }
        }

        private static <T> T read(String json, Class<T> type) {
            try {
                return MAPPER.readValue(json, type);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(UNREADABLE, e);
            }
        }

        private static String write(Object value) {
            try {
                return MAPPER.writeValueAsString(value);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(UNSAVED, e);
            }
        }
    }
}
