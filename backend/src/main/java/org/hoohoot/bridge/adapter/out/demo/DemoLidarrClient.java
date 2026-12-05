package org.hoohoot.bridge.adapter.out.demo;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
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
import org.hoohoot.bridge.domain.NamedId;

final class DemoLidarrClient implements LidarrClient {

    private static final int TRACK_COUNT = 10;
    private static final int DOWNLOAD_READS = 3;

    private record Release(String title, String musicbrainzId) {
    }

    private static final Map<String, List<Release>> DISCOGRAPHIES = Map.of(
            "mb-artist-ledzep", List.of(
                    new Release("Led Zeppelin IV", "mb-album-2"),
                    new Release("Led Zeppelin IV (Remaster)", "mb-album-2b")),
            "mb-artist-pinkfloyd", List.of(new Release("The Wall", "mb-album-4")),
            "mb-artist-lennon", List.of(new Release("Imagine", "mb-album-5")));

    private final Consumer<String> albumCompleted;
    private final Map<Integer, LidarrArtist> artists = new LinkedHashMap<>();
    private final Map<Integer, LidarrAlbum> albums = new LinkedHashMap<>();
    private final Map<Integer, LidarrCommand> commands = new LinkedHashMap<>();
    private final Map<Integer, Integer> queue = new LinkedHashMap<>();
    private final Map<Integer, Integer> queueReads = new LinkedHashMap<>();
    private int nextId = 1;

    DemoLidarrClient(Consumer<String> albumCompleted) {
        this.albumCompleted = albumCompleted;
    }

    @Override
    public boolean testConnection() {
        return true;
    }

    @Override
    public List<LidarrRootFolder> getRootFolders() {
        return List.of(new LidarrRootFolder(1, "Music", "/music/", true, 500_000_000_000L));
    }

    @Override
    public List<LidarrQualityProfile> getQualityProfiles() {
        return List.of(new LidarrQualityProfile(1, "Lossless"), new LidarrQualityProfile(2, "Standard"));
    }

    @Override
    public List<LidarrMetadataProfile> getMetadataProfiles() {
        return List.of(new LidarrMetadataProfile(1, "Standard",
                List.of(primary(1, "Album", true), primary(2, "Single", false), primary(3, "EP", true)),
                List.of(secondary(1, "Compilation", false), secondary(2, "Live", false)),
                List.of(new LidarrMetadataProfile.ReleaseStatus(new NamedId(1, "Official"), true))));
    }

    @Override
    public synchronized LidarrArtist getArtist(int artistId) {
        LidarrArtist artist = artists.get(artistId);
        if (artist == null) {
            throw missing("artist", artistId);
        }
        if (artist.addOptions() != null) {
            finishAdding(artist);
        }
        return artist;
    }

    @Override
    public synchronized Optional<LidarrArtist> getArtistByMbId(String mbId) {
        return artists.values().stream().filter(artist -> artist.foreignArtistId().equals(mbId)).findFirst();
    }

    @Override
    public synchronized LidarrArtist addArtist(LidarrNewArtist request) {
        if (isEmpty(request.artistName()) || isEmpty(request.foreignArtistId())
                || getArtistByMbId(request.foreignArtistId()).isPresent()) {
            throw new LidarrException("Lidarr POST /api/v1/artist answered 400", LidarrException.Kind.NOT_APPLIED);
        }
        int id = nextId++;
        LidarrArtist artist = new LidarrArtist(id, request.artistName(), request.foreignArtistId(), false, "none",
                request.qualityProfileId(), request.metadataProfileId(), request.rootFolderPath() + "Artist-" + id,
                request.rootFolderPath(), null, new LidarrAddOptions("none", false));
        artists.put(id, artist);
        return artist;
    }

    @Override
    public Optional<LidarrAlbum> lookupAlbum(String mbId) {
        return Optional.empty();
    }

    @Override
    public synchronized List<LidarrAlbum> getAlbumsByArtist(int artistId) {
        return albums.values().stream().filter(album -> album.artistId() == artistId).toList();
    }

    @Override
    public synchronized void setAlbumMonitored(List<Integer> albumIds, boolean monitored) {
        albums.replaceAll((id, album) -> albumIds.contains(id)
                ? changed(album, monitored, filesOf(album))
                : album);
    }

    @Override
    public synchronized LidarrCommand searchAlbums(List<Integer> albumIds) {
        LidarrCommand command = new LidarrCommand(nextId++, "AlbumSearch", "started", now(), null, null);
        commands.put(command.id(), command);
        for (int albumId : albumIds) {
            int itemId = nextId++;
            queue.put(itemId, albumId);
            queueReads.put(itemId, 0);
        }
        return command;
    }

    @Override
    public synchronized List<LidarrQueueItem> getQueue() {
        List<LidarrQueueItem> items = new ArrayList<>();
        for (Integer itemId : List.copyOf(queue.keySet())) {
            int albumId = queue.get(itemId);
            if (queueReads.merge(itemId, 1, Integer::sum) >= DOWNLOAD_READS) {
                LidarrAlbum album = albums.get(albumId);
                if (album != null) {
                    albums.put(albumId, changed(album, album.monitored(), TRACK_COUNT));
                    albumCompleted.accept(album.foreignAlbumId());
                }
                queue.remove(itemId);
                queueReads.remove(itemId);
            } else {
                items.add(new LidarrQueueItem(itemId, null, albumId, "Downloading album " + albumId, "downloading",
                        500_000_000, 250_000_000, null, null, null, "downloading", "ok", null, null));
            }
        }
        return items;
    }

    @Override
    public synchronized LidarrCommand getCommand(int commandId) {
        LidarrCommand command = commands.get(commandId);
        if (command == null) {
            throw missing("command", commandId);
        }
        if (command.status().equals("started")) {
            commands.put(commandId, new LidarrCommand(command.id(), command.name(), "completed", command.queued(),
                    command.started(), now()));
        }
        return command;
    }

    @Override
    public synchronized LidarrAlbum getAlbum(int albumId) {
        LidarrAlbum album = albums.get(albumId);
        if (album == null) {
            throw missing("album", albumId);
        }
        return album;
    }

    private void finishAdding(LidarrArtist artist) {
        for (Release release : DISCOGRAPHIES.getOrDefault(artist.foreignArtistId(), List.of())) {
            int id = nextId++;
            albums.put(id, new LidarrAlbum(id, release.title(), release.musicbrainzId(), artist.id(), false,
                    artist.qualityProfileId(), null, statistics(0, false), null, null));
        }
        albums.replaceAll((id, album) -> album.artistId() == artist.id()
                ? new LidarrAlbum(album.id(), album.title(), album.foreignAlbumId(), album.artistId(), false,
                        album.profileId(), album.releaseDate(), album.statistics(), album.artist(), album.releases())
                : album);
        artists.put(artist.id(), new LidarrArtist(artist.id(), artist.artistName(), artist.foreignArtistId(),
                artist.monitored(), artist.monitorNewItems(), artist.qualityProfileId(), artist.metadataProfileId(),
                artist.path(), artist.rootFolderPath(), artist.statistics(), null));
    }

    private static LidarrAlbum changed(LidarrAlbum album, boolean monitored, int files) {
        return new LidarrAlbum(album.id(), album.title(), album.foreignAlbumId(), album.artistId(), monitored,
                album.profileId(), album.releaseDate(), statistics(files, monitored), album.artist(), album.releases());
    }

    private static int filesOf(LidarrAlbum album) {
        return Objects.isNull(album.statistics()) ? 0 : album.statistics().trackFileCount();
    }

    private static LidarrAlbumStatistics statistics(int files, boolean monitored) {
        return new LidarrAlbumStatistics(files, monitored ? TRACK_COUNT : files, TRACK_COUNT, files * 50_000_000L,
                files * 100.0 / TRACK_COUNT);
    }

    private static LidarrMetadataProfile.PrimaryAlbumType primary(int id, String name, boolean allowed) {
        return new LidarrMetadataProfile.PrimaryAlbumType(new NamedId(id, name), allowed);
    }

    private static LidarrMetadataProfile.SecondaryAlbumType secondary(int id, String name, boolean allowed) {
        return new LidarrMetadataProfile.SecondaryAlbumType(new NamedId(id, name), allowed);
    }

    private static boolean isEmpty(String value) {
        return value == null || value.isEmpty();
    }

    private static String now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS).toString();
    }

    private static LidarrException missing(String kind, int id) {
        return new LidarrException("Lidarr GET /api/v1/" + kind + "/" + id + " answered 404",
                LidarrException.Kind.NOT_APPLIED);
    }
}
