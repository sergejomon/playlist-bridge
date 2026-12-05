package org.hoohoot.bridge.application;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.hoohoot.bridge.domain.LidarrAddOptions;
import org.hoohoot.bridge.domain.LidarrAlbum;
import org.hoohoot.bridge.domain.LidarrAlbumStatistics;
import org.hoohoot.bridge.domain.LidarrArtist;
import org.hoohoot.bridge.domain.LidarrClient;
import org.hoohoot.bridge.domain.LidarrCommand;
import org.hoohoot.bridge.domain.LidarrException;
import org.hoohoot.bridge.domain.LidarrMetadataProfile;
import org.hoohoot.bridge.domain.LidarrNewArtist;
import org.hoohoot.bridge.domain.LidarrQualityProfile;
import org.hoohoot.bridge.domain.LidarrQueueItem;
import org.hoohoot.bridge.domain.LidarrRootFolder;
import org.hoohoot.bridge.domain.LidarrFixtures;

final class FakeLidarr implements LidarrClient {

    record Write(String method, Object body) {
    }

    record Monitor(List<Integer> albumIds, boolean monitored) {
    }

    record Search(List<Integer> albumIds) {
    }

    private static final class Failure {
        LidarrException.Kind kind;
        boolean applied;
        int times = 1;
        int skip;
    }

    final List<LidarrRootFolder> rootFolders = new ArrayList<>(List.of(new LidarrRootFolder(1, "Music", "/music/", true, null)));
    final List<LidarrQualityProfile> qualityProfiles = new ArrayList<>(List.of(new LidarrQualityProfile(2, "Lossless")));
    final List<LidarrMetadataProfile> metadataProfiles = new ArrayList<>(List.of(
            LidarrFixtures.metadataProfile(1, "Own", "Album", "EP"),
            LidarrFixtures.metadataProfile(3, "Chosen", "Album")));
    final List<LidarrArtist> artists = new ArrayList<>();
    final List<LidarrAlbum> albums = new ArrayList<>();
    final List<LidarrQueueItem> queue = new ArrayList<>();
    final List<LidarrCommand> commands = new ArrayList<>();
    final Map<String, LidarrAlbum> lookups = new HashMap<>();
    final Map<String, List<String>> discography = Map.of("ar-1", List.of("rg-1", "rg-2"), "ar-2", List.of("rg-3"));
    final List<Write> writes = new ArrayList<>();
    final List<String> calls = new ArrayList<>();
    final Map<String, Runnable> hooks = new HashMap<>();
    int pendingReads = 1;
    String brokenArtist;
    private final Map<String, Failure> failures = new HashMap<>();
    private final Map<Integer, Integer> reads = new HashMap<>();
    private int nextId = 100;

    void fail(String method, LidarrException.Kind kind) {
        fail(method, kind, false, 0);
    }

    synchronized void fail(String method, LidarrException.Kind kind, boolean applied, int skip) {
        Failure failure = new Failure();
        failure.kind = kind;
        failure.applied = applied;
        failure.skip = skip;
        failures.put(method, failure);
    }

    synchronized void recover() {
        failures.clear();
    }

    synchronized List<Object> written(String method) {
        return writes.stream().filter(write -> write.method().equals(method)).map(Write::body).toList();
    }

    synchronized List<String> writtenMethods() {
        return writes.stream().map(Write::method).toList();
    }

    void files(int index, int files) {
        LidarrAlbum album = albums.get(index);
        albums.set(index, copy(album, album.monitored(), new LidarrAlbumStatistics(files, files, 10, 0, 0)));
    }

    void monitored(int index, boolean monitored) {
        LidarrAlbum album = albums.get(index);
        albums.set(index, copy(album, monitored, album.statistics()));
    }

    void commandStatus(String status) {
        LidarrCommand command = commands.getFirst();
        commands.set(0, new LidarrCommand(command.id(), command.name(), status, command.queued(), null, null));
    }

    private static LidarrAlbum copy(LidarrAlbum album, boolean monitored, LidarrAlbumStatistics statistics) {
        return new LidarrAlbum(album.id(), album.title(), album.foreignAlbumId(), album.artistId(), monitored,
                album.profileId(), album.releaseDate(), statistics, album.artist(), album.releases());
    }

    private <T> T call(String method, Supplier<T> action) {
        Runnable hook;
        synchronized (this) {
            hook = hooks.get(method);
        }
        if (hook != null) {
            hook.run();
        }
        synchronized (this) {
            calls.add(method);
            Failure failure = failures.get(method);
            if (failure != null && failure.skip > 0) {
                failure.skip--;
            } else if (failure != null && failure.times > 0) {
                failure.times--;
                if (failure.applied) {
                    action.get();
                }
                throw new LidarrException("fake " + method + " " + failure.kind, failure.kind);
            }
            return action.get();
        }
    }

    private <T> T write(String method, Object body, Supplier<T> action) {
        synchronized (this) {
            writes.add(new Write(method, body));
        }
        return call(method, action);
    }

    @Override
    public boolean testConnection() {
        return true;
    }

    @Override
    public List<LidarrRootFolder> getRootFolders() {
        return call("getRootFolders", () -> List.copyOf(rootFolders));
    }

    @Override
    public List<LidarrQualityProfile> getQualityProfiles() {
        return call("getQualityProfiles", () -> List.copyOf(qualityProfiles));
    }

    @Override
    public List<LidarrMetadataProfile> getMetadataProfiles() {
        return call("getMetadataProfiles", () -> List.copyOf(metadataProfiles));
    }

    @Override
    public LidarrArtist getArtist(int artistId) {
        return call("getArtist", () -> {
            LidarrArtist artist = artists.stream().filter(a -> a.id() == artistId).findFirst().orElseThrow();
            if (artist.addOptions() != null && reads.merge(artistId, 1, Integer::sum) >= pendingReads) {
                finishAdding(artist);
            }
            return artist;
        });
    }

    @Override
    public Optional<LidarrArtist> getArtistByMbId(String mbId) {
        return call("getArtistByMbId", () -> {
            if (mbId.equals(brokenArtist)) {
                throw new IllegalStateException("no answer");
            }
            return artists.stream().filter(a -> a.foreignArtistId().equals(mbId)).findFirst();
        });
    }

    @Override
    public LidarrArtist addArtist(LidarrNewArtist request) {
        return write("addArtist", request, () -> {
            LidarrArtist artist = new LidarrArtist(nextId++, request.artistName(), request.foreignArtistId(), false,
                    "none", request.qualityProfileId(), request.metadataProfileId(),
                    "/music/" + request.foreignArtistId(), "/music/", null, new LidarrAddOptions("none", false));
            artists.add(artist);
            return artist;
        });
    }

    @Override
    public List<LidarrAlbum> getAlbumsByArtist(int artistId) {
        return call("getAlbumsByArtist", () -> albums.stream().filter(a -> a.artistId() == artistId).toList());
    }

    @Override
    public Optional<LidarrAlbum> lookupAlbum(String mbId) {
        return call("lookupAlbum", () -> Optional.ofNullable(lookups.get(mbId)));
    }

    @Override
    public void setAlbumMonitored(List<Integer> albumIds, boolean monitored) {
        write("setAlbumMonitored", new Monitor(List.copyOf(albumIds), monitored), () -> {
            albums.replaceAll(a -> albumIds.contains(a.id()) ? copy(a, monitored, a.statistics()) : a);
            return null;
        });
    }

    @Override
    public LidarrCommand searchAlbums(List<Integer> albumIds) {
        return write("searchAlbums", new Search(List.copyOf(albumIds)), () -> {
            LidarrCommand command = new LidarrCommand(nextId++, "AlbumSearch", "started", "", null, null);
            commands.add(command);
            return command;
        });
    }

    @Override
    public List<LidarrQueueItem> getQueue() {
        return call("getQueue", () -> List.copyOf(queue));
    }

    @Override
    public LidarrCommand getCommand(int commandId) {
        return call("getCommand", () -> commands.stream().filter(c -> c.id() == commandId).findFirst().orElseThrow());
    }

    @Override
    public LidarrAlbum getAlbum(int albumId) {
        return call("getAlbum", () -> albums.stream().filter(a -> a.id() == albumId).findFirst().orElseThrow());
    }

    private void finishAdding(LidarrArtist artist) {
        for (String mbId : discography.getOrDefault(artist.foreignArtistId(), List.of())) {
            albums.add(LidarrFixtures.album(nextId++, artist.id(), mbId));
        }
        albums.replaceAll(a -> a.artistId() == artist.id() ? copy(a, false, a.statistics()) : a);
        artists.replaceAll(a -> a.id() == artist.id()
                ? new LidarrArtist(a.id(), a.artistName(), a.foreignArtistId(), a.monitored(), a.monitorNewItems(),
                        a.qualityProfileId(), a.metadataProfileId(), a.path(), a.rootFolderPath(), null, null)
                : a);
    }
}
