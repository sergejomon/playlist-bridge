import type {
  BridgeOverview,
  AlbumCandidate,
  AlbumGroup,
  AlbumRequest,
  ConfirmSummary,
  PlannedAlbum,
  SpotifyTrack,
  SyncPreview,
  TrackMatch,
} from '../client/src/types'

export function spotifyTrack(overrides: Partial<SpotifyTrack> = {}): SpotifyTrack {
  return {
    id: 'st-1',
    name: 'Song',
    artists: ['Artist'],
    album: 'Album',
    albumId: 'album-1',
    durationMs: 200000,
    trackNumber: 1,
    discNumber: 1,
    ...overrides,
  }
}

export function trackMatch(overrides: Partial<TrackMatch> = {}): TrackMatch {
  return {
    position: 0,
    spotifyTrack: spotifyTrack(),
    confidence: 'exact',
    ...overrides,
  }
}

export function candidate(overrides: Partial<AlbumCandidate> = {}): AlbumCandidate {
  return {
    musicbrainzId: 'mb-1',
    name: 'Release',
    artist: 'Artist',
    artistMbId: 'artist-mb-1',
    year: 1971,
    type: 'Album',
    secondaryTypes: [],
    matchedTrackIds: ['st-1'],
    ...overrides,
  }
}

export function albumGroup(overrides: Partial<AlbumGroup> = {}): AlbumGroup {
  return {
    spotifyAlbumId: 'album-1',
    albumName: 'Album',
    artistName: 'Artist',
    tracks: [trackMatch({ confidence: 'none' }), trackMatch({ position: 1, spotifyTrack: spotifyTrack({ id: 'st-2' }), confidence: 'none' })],
    candidates: [],
    ...overrides,
  }
}

export function albumRequest(overrides: Partial<AlbumRequest> = {}): AlbumRequest {
  return {
    musicbrainzId: 'mb-1',
    albumName: 'Album',
    artistName: 'Artist',
    artistMbId: 'artist-mb-1',
    status: 'pending',
    step: 'queued',
    ...overrides,
  }
}

export function plannedAlbum(overrides: Partial<PlannedAlbum> = {}): PlannedAlbum {
  return {
    musicbrainzId: 'mb-1',
    albumName: 'Album',
    artistName: 'Artist',
    artistMbId: 'artist-mb-1',
    groupIds: ['album-1'],
    action: 'add_artist_and_search',
    alreadyRequested: false,
    artistUnmonitored: false,
    albumMonitoredIncomplete: false,
    ...overrides,
  }
}

export function confirmSummary(overrides: Partial<ConfirmSummary> = {}): ConfirmSummary {
  return {
    planId: 'plan-1',
    albums: [plannedAlbum()],
    artistsToAdd: [],
    unmonitoredArtists: [],
    existingAlbums: [],
    warnings: [],
    matchedCount: 0,
    undecidedCount: 0,
    rejectedCount: 0,
    skippedGroupCount: 0,
    ...overrides,
  }
}

export function syncPreview(overrides: Partial<SyncPreview> = {}): SyncPreview {
  return {
    previewId: 'preview-1',
    mode: 'create',
    playlistName: 'Road Trip',
    toAdd: [],
    toRemove: [],
    toKeep: [],
    addCount: 0,
    removeCount: 0,
    keepCount: 0,
    shrinkCount: 0,
    orderChanged: false,
    manualRemovals: [],
    missingTracks: [],
    undecidedTracks: [],
    requiredApprovals: [],
    warnings: [],
    ...overrides,
  }
}

export function bridgeOverview(overrides: Partial<BridgeOverview> = {}): BridgeOverview {
  return {
    playlistId: 'pl-1', playlistName: 'List', active: false, busy: false, trackCount: 5, matchedCount: 2,
    openAlbumCount: 0, requestCount: 0, completedCount: 0, attentionCount: 0, synced: false, ...overrides,
  }
}
