package org.hoohoot.bridge.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

public final class ConfirmSummaries {

    private ConfirmSummaries() {
    }

    private static final class Choice {
        final String musicbrainzId;
        final String albumName;
        String artistName;
        AlbumCandidate candidate;
        final List<String> groupIds = new ArrayList<>();

        Choice(String musicbrainzId, String albumName, String artistName, AlbumCandidate candidate) {
            this.musicbrainzId = musicbrainzId;
            this.albumName = albumName;
            this.artistName = artistName;
            this.candidate = candidate;
        }
    }

    private record Snapshot(
            LidarrClient lidarr,
            List<LidarrRootFolder> rootFolders,
            List<LidarrMetadataProfile> metadataProfiles,
            List<LidarrQueueItem> queue,
            LidarrRootFolder rootFolder,
            LidarrQualityProfile qualityProfile,
            LidarrMetadataProfile metadataProfile,
            Function<AlbumCandidate, AlbumOwner> owner,
            Function<String, Optional<LidarrArtist>> artist,
            Function<Integer, List<LidarrAlbum>> albums) {
    }

    private record Evaluated(PlannedAlbum planned, Object state) {
    }

    private static final class Draft {
        private final Choice choice;
        private final boolean requested;
        String artistName;
        String artistMbId;
        Integer lidarrArtistId;
        Integer lidarrAlbumId;
        PlannedAlbum.MetadataProfile metadataProfile;
        LidarrState.TrackCounts counts = LidarrState.TrackCounts.UNKNOWN;

        Draft(Choice choice, boolean requested) {
            this.choice = choice;
            this.requested = requested;
            artistName = choice.artistName;
            artistMbId = choice.candidate == null ? null : choice.candidate.artistMbId();
        }

        Evaluated blocked(String reason, Object state) {
            return new Evaluated(planned(PlanAction.BLOCKED, reason, false, false, null), state);
        }

        PlannedAlbum planned(PlanAction action, String reason, boolean artistUnmonitored,
                boolean albumMonitoredIncomplete, LidarrState.QueueOutcome queued) {
            return new PlannedAlbum(choice.musicbrainzId, choice.albumName, artistName, artistMbId,
                    List.copyOf(choice.groupIds), action, reason, requested, lidarrArtistId, lidarrAlbumId,
                    artistUnmonitored, albumMonitoredIncomplete, metadataProfile, counts.trackFileCount(),
                    counts.totalTrackCount(), queued == null ? null : queued.status(),
                    queued == null ? null : queued.message());
        }
    }

    public static ConfirmSummary build(PlaylistSession session, LidarrClient lidarr) {
        return build(session, lidarr, UnaryOperator.identity());
    }

    public static ConfirmSummary build(PlaylistSession session, LidarrClient lidarr,
            UnaryOperator<LidarrOptions> offered) {
        Snapshot snapshot = readSnapshot(session, lidarr, offered);
        Set<String> requested = session.albumRequests().stream()
                .filter(request -> request.status() != AlbumRequestStatus.NEEDS_APPROVAL)
                .map(AlbumRequest::musicbrainzId)
                .collect(Collectors.toSet());
        List<Evaluated> evaluated = collectChoices(session).stream()
                .map(choice -> evaluate(choice, snapshot, requested.contains(choice.musicbrainzId)))
                .toList();

        List<PlannedAlbum> albums = evaluated.stream().map(Evaluated::planned).toList();
        List<PlannedAlbum> open = albums.stream().filter(album -> !album.alreadyRequested()).toList();
        int undecided = (int) session.matches().stream()
                .filter(match -> Boolean.TRUE.equals(match.doubtful()) && match.userAccepted() == null)
                .count();

        return new ConfirmSummary(
                planId(session, evaluated),
                albums,
                artistsToAdd(open, snapshot),
                unmonitoredArtists(open),
                open.stream()
                        .filter(PlannedAlbum::albumMonitoredIncomplete)
                        .map(album -> new ConfirmSummary.ExistingAlbum(album.musicbrainzId(), album.albumName(),
                                album.artistName(), album.lidarrAlbumId()))
                        .toList(),
                warnings(open, undecided),
                (int) session.matches().stream().filter(Matching::matchCounts).count(),
                undecided,
                (int) session.matches().stream().filter(Matching::isRejected).count(),
                (int) session.albumGroups().stream().filter(group -> Boolean.TRUE.equals(group.skipped())).count());
    }

    private static List<Choice> collectChoices(PlaylistSession session) {
        Map<String, Choice> choices = new LinkedHashMap<>();
        for (AlbumGroup group : session.albumGroups()) {
            if (Boolean.TRUE.equals(group.skipped())) {
                continue;
            }
            AlbumCandidate candidate = group.candidates().stream()
                    .filter(c -> c.musicbrainzId().equals(group.selectedCandidateId()))
                    .findFirst()
                    .orElse(null);
            if (candidate == null) {
                Choice missing = new Choice("", group.albumName(), group.artistName(), null);
                missing.groupIds.add(group.spotifyAlbumId());
                choices.put("group:" + group.spotifyAlbumId(), missing);
                continue;
            }
            Choice choice = choices.get(candidate.musicbrainzId());
            if (choice == null) {
                choice = new Choice(candidate.musicbrainzId(), candidate.name(), candidate.artist(), candidate);
                choices.put(candidate.musicbrainzId(), choice);
            } else if (!Text.present(choice.candidate.artistMbId()) && Text.present(candidate.artistMbId())) {
                choice.candidate = candidate;
                choice.artistName = candidate.artist();
            }
            choice.groupIds.add(group.spotifyAlbumId());
        }
        return List.copyOf(choices.values());
    }

    private static Snapshot readSnapshot(PlaylistSession session, LidarrClient lidarr,
            UnaryOperator<LidarrOptions> offered) {
        List<LidarrRootFolder> rootFolders = lidarr.getRootFolders();
        List<LidarrQualityProfile> qualityProfiles = lidarr.getQualityProfiles();
        List<LidarrMetadataProfile> metadataProfiles = lidarr.getMetadataProfiles();
        List<LidarrQueueItem> queue = lidarr.getQueue();
        LidarrOptions selectable = offered.apply(new LidarrOptions(rootFolders, qualityProfiles, metadataProfiles));
        return new Snapshot(
                lidarr,
                rootFolders,
                metadataProfiles,
                queue,
                selectable.rootFolders().stream()
                        .filter(f -> Objects.equals(f.id(), session.lidarrRootFolderId()))
                        .findFirst()
                        .orElse(null),
                selectable.qualityProfiles().stream()
                        .filter(p -> Objects.equals(p.id(), session.lidarrQualityProfileId()))
                        .findFirst()
                        .orElse(null),
                selectable.metadataProfiles().stream()
                        .filter(p -> Objects.equals(p.id(), session.lidarrMetadataProfileId()))
                        .findFirst()
                        .orElse(null),
                new Memo<>(candidate -> AlbumOwner.find(candidate, lidarr)),
                new Memo<>(lidarr::getArtistByMbId),
                new Memo<>(lidarr::getAlbumsByArtist));
    }

    private static Evaluated evaluate(Choice choice, Snapshot lidarr, boolean requested) {
        Draft draft = new Draft(choice, requested);
        AlbumCandidate candidate = choice.candidate;
        if (candidate == null) {
            return draft.blocked(
                    "Album choice is required for \"" + choice.albumName + "\". Select a release or skip it.", null);
        }
        AlbumOwner owner = lidarr.owner().apply(candidate);
        if (!Text.present(owner.mbId()) || !Text.present(owner.name())) {
            return draft.blocked(Objects.requireNonNullElse(owner.reason(), "The artist of this release is not known"), null);
        }
        draft.artistMbId = owner.mbId();
        draft.artistName = owner.name();
        return lidarr.artist().apply(owner.mbId())
                .map(artist -> evaluateExisting(draft, candidate, artist, lidarr))
                .orElseGet(() -> evaluateNew(draft, candidate, lidarr));
    }

    private static Evaluated evaluateNew(Draft draft, AlbumCandidate candidate, Snapshot lidarr) {
        LidarrRootFolder rootFolder = lidarr.rootFolder();
        LidarrQualityProfile qualityProfile = lidarr.qualityProfile();
        LidarrMetadataProfile metadataProfile = lidarr.metadataProfile();
        if (rootFolder == null || qualityProfile == null || metadataProfile == null) {
            return draft.blocked("Select existing Lidarr options before adding this artist", null);
        }
        Object state = Arrays.asList(rootFolder.id(), rootFolder.path(), rootFolder.accessible(), qualityProfile.id(),
                metadataProfile);
        draft.metadataProfile = new PlannedAlbum.MetadataProfile(metadataProfile.id(), metadataProfile.name(),
                PlannedAlbum.ProfileSource.SELECTED);
        if (!rootFolder.accessible()) {
            return draft.blocked(notAccessible(rootFolder), state);
        }
        return disallowedType(candidate, metadataProfile)
                .map(reason -> draft.blocked(reason, state))
                .orElseGet(() -> new Evaluated(
                        draft.planned(PlanAction.ADD_ARTIST_AND_SEARCH, null, false, false, null), state));
    }

    private static Evaluated evaluateExisting(Draft draft, AlbumCandidate candidate, LidarrArtist artist,
            Snapshot lidarr) {
        boolean pending = artist.addOptions() != null;
        LidarrAlbum album = lidarr.albums().apply(artist.id()).stream()
                .filter(a -> candidate.musicbrainzId().equals(a.foreignAlbumId()))
                .findFirst()
                .orElse(null);
        LidarrMetadataProfile profile = lidarr.metadataProfiles().stream()
                .filter(p -> p.id() == artist.metadataProfileId())
                .findFirst()
                .orElse(null);
        LidarrState.QueueOutcome queued = album == null
                ? null
                : LidarrState.queueOutcome(lidarr.queue(), album.id()).orElse(null);
        LidarrState.TrackCounts counts = album == null ? LidarrState.TrackCounts.UNKNOWN : LidarrState.trackCounts(album);
        LidarrRootFolder folder = artistFolder(artist, lidarr.rootFolders()).orElse(null);
        Object state = Arrays.asList(
                artist.id(),
                artist.monitored(),
                artist.metadataProfileId(),
                artist.qualityProfileId(),
                artist.path(),
                pending,
                album == null ? null : album.id(),
                album == null ? null : album.monitored(),
                counts.trackFileCount(),
                counts.totalTrackCount(),
                queued != null,
                folder == null ? null : folder.accessible(),
                profile);
        draft.lidarrArtistId = artist.id();
        draft.lidarrAlbumId = album == null ? null : album.id();
        draft.metadataProfile = profile == null
                ? null
                : new PlannedAlbum.MetadataProfile(profile.id(), profile.name(), PlannedAlbum.ProfileSource.ARTIST);
        draft.counts = counts;

        if (album != null && LidarrState.isComplete(album)) {
            return new Evaluated(draft.planned(PlanAction.ALREADY_COMPLETE, null, false, false, null), state);
        }
        if (queued != null) {
            return new Evaluated(draft.planned(PlanAction.ALREADY_DOWNLOADING, null, false, false, queued), state);
        }
        if (folder != null && !folder.accessible()) {
            return draft.blocked(notAccessible(folder), state);
        }
        if (profile == null) {
            return draft.blocked("The metadata profile of this artist was not found in Lidarr", state);
        }
        Optional<String> reason = disallowedType(candidate, profile);
        if (reason.isPresent()) {
            return draft.blocked(reason.get(), state);
        }
        if (album == null && !pending) {
            return draft.blocked("Lidarr does not list this album for the existing artist", state);
        }
        return new Evaluated(draft.planned(PlanAction.SEARCH_EXISTING, null, !artist.monitored(),
                album != null && album.monitored(), null), state);
    }

    private static String notAccessible(LidarrRootFolder folder) {
        return "The root folder " + folder.path() + " is not accessible";
    }

    private static Optional<String> disallowedType(AlbumCandidate candidate, LidarrMetadataProfile profile) {
        String prefix = "Metadata profile \"" + profile.name() + "\" does not allow ";
        String primary = Objects.requireNonNullElse(candidate.type(), "Other");
        if (profile.primaryAlbumTypes().stream()
                .noneMatch(t -> t.allowed() && t.albumType().name().equalsIgnoreCase(primary))) {
            return Optional.of(prefix + "the type " + primary);
        }
        List<String> secondary = Objects.requireNonNullElse(candidate.secondaryTypes(), List.of());
        if (secondary.isEmpty()) {
            return profile.secondaryAlbumTypes().stream()
                    .filter(t -> t.albumType().name().equalsIgnoreCase("Studio"))
                    .findFirst()
                    .filter(studio -> !studio.allowed())
                    .map(studio -> prefix + "studio releases");
        }
        return secondary.stream()
                .filter(name -> profile.secondaryAlbumTypes().stream()
                        .noneMatch(t -> t.allowed() && t.albumType().name().equalsIgnoreCase(name)))
                .findFirst()
                .map(name -> prefix + "the secondary type " + name);
    }

    private static String folderPath(String path) {
        return path.replaceFirst("(?<!/)/+\\z", "") + "/";
    }

    private static Optional<LidarrRootFolder> artistFolder(LidarrArtist artist, List<LidarrRootFolder> folders) {
        String location = folderPath(Text.present(artist.rootFolderPath()) ? artist.rootFolderPath() : artist.path());
        return folders.stream()
                .filter(folder -> location.startsWith(folderPath(folder.path())))
                .sorted(Comparator.comparingInt((LidarrRootFolder folder) -> folder.path().length()).reversed())
                .findFirst();
    }

    private static List<PlannedArtist> artistsToAdd(List<PlannedAlbum> albums, Snapshot lidarr) {
        LidarrRootFolder rootFolder = lidarr.rootFolder();
        LidarrQualityProfile qualityProfile = lidarr.qualityProfile();
        LidarrMetadataProfile metadataProfile = lidarr.metadataProfile();
        if (rootFolder == null || qualityProfile == null || metadataProfile == null) {
            return List.of();
        }
        Map<String, PlannedArtist> artists = new LinkedHashMap<>();
        for (PlannedAlbum album : albums) {
            if (album.action() == PlanAction.ADD_ARTIST_AND_SEARCH && album.artistMbId() != null) {
                artists.putIfAbsent(album.artistMbId(), new PlannedArtist(
                        album.artistMbId(),
                        album.artistName(),
                        new PlannedArtist.RootFolder(rootFolder.id(), rootFolder.path()),
                        new NamedId(qualityProfile.id(), qualityProfile.name()),
                        new NamedId(metadataProfile.id(), metadataProfile.name())));
            }
        }
        return List.copyOf(artists.values());
    }

    private static List<ConfirmSummary.UnmonitoredArtist> unmonitoredArtists(List<PlannedAlbum> albums) {
        Map<Integer, ConfirmSummary.UnmonitoredArtist> artists = new LinkedHashMap<>();
        for (PlannedAlbum album : albums) {
            if (!album.artistUnmonitored() || album.lidarrArtistId() == null) {
                continue;
            }
            artists.computeIfAbsent(album.lidarrArtistId(),
                            id -> new ConfirmSummary.UnmonitoredArtist(id, album.artistName(), new ArrayList<>()))
                    .musicbrainzIds()
                    .add(album.musicbrainzId());
        }
        return List.copyOf(artists.values());
    }

    private static List<String> warnings(List<PlannedAlbum> albums, int undecided) {
        List<String> warnings = new ArrayList<>();
        if (undecided > 0) {
            warnings.add(undecided + " doubtful match(es) are undecided");
        }
        for (PlannedAlbum album : albums) {
            if (album.metadataProfile() != null && album.metadataProfile().source() == PlannedAlbum.ProfileSource.ARTIST) {
                warnings.add("\"" + album.albumName() + "\": " + album.artistName()
                        + " is already in Lidarr, so its own metadata profile \"" + album.metadataProfile().name()
                        + "\" applies");
            }
        }
        return warnings;
    }

    private static String planId(PlaylistSession session, List<Evaluated> evaluated) {
        List<String> hashed = evaluated.stream().map(ConfirmSummaries::fingerprint).sorted().toList();
        List<Integer> options = Arrays.asList(session.lidarrRootFolderId(), session.lidarrQualityProfileId(),
                session.lidarrMetadataProfileId());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(Json.write(List.of(options, hashed)).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String fingerprint(Evaluated evaluated) {
        PlannedAlbum planned = evaluated.planned();
        return Json.write(planned.alreadyRequested()
                ? List.of(planned.musicbrainzId(), "requested")
                : Arrays.asList(planned.musicbrainzId(), planned.groupIds(), planned.albumName(), planned.artistName(),
                        planned.artistMbId(), planned.action(), planned.reason(), evaluated.state()));
    }
}
