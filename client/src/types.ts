export interface AppStatus {
  configured: boolean
  demo: boolean
  hasSession: boolean
  hasLidarr: boolean
  hasNavidrome: boolean
  hasSpotify: boolean
  spotifyConnected: boolean
  connected: boolean
  canLeaveDemo: boolean
  demoAvailable: boolean
  playlistName?: string
  username: string
  apiUrl?: string
}

export interface DemoConnectBody {
  demo: true
}

export interface ApiToken {
  id: string
  name: string
  createdAt: string
  lastUsedAt?: string
}

export interface CreatedToken {
  id: string
  token: string
}

export interface SpotifyPlaylist {
  id: string
  name: string
  trackCount: number
  imageUrl?: string
}

export interface SpotifyTrack {
  id: string
  name: string
  artists: string[]
  album: string
  albumId: string
  isrc?: string
  durationMs: number
  trackNumber: number
  discNumber: number
}

export interface NavidromeSong {
  id: string
  title: string
  artist: string
  album: string
  albumId: string
  musicBrainzId?: string
  isrc?: string
  isrcs?: string[]
  duration: number
  track: number
  discNumber: number
}

export type Confidence = 'exact' | 'high' | 'low' | 'none'

export interface TrackMatch {
  position: number
  spotifyTrack: SpotifyTrack
  navidromeMatch?: NavidromeSong
  confidence: Confidence
  matchMethod?: 'isrc' | 'title-artist' | 'title-album'
  closest?: NavidromeSong
  doubtful?: boolean
  userAccepted?: boolean
}

export interface AlbumCandidate {
  musicbrainzId: string
  name: string
  artist: string
  artistMbId?: string
  year?: number
  type?: string
  secondaryTypes?: string[]
  trackCount?: number
  matchedTrackIds: string[]
  probableTrackIds?: string[]
}

export type SearchMode = 'auto' | 'song' | 'album' | 'artist' | 'mbid'

export interface SearchRequest {
  mode: SearchMode
  trackId?: string
  artist?: string
  title?: string
  album?: string
  mbid?: string
}

export interface LidarrPage {
  url: string
}

export interface Edition {
  id: string
  title: string
  date?: string
  country?: string
  format?: string
  trackCount?: number
  official: boolean
}

export type SongState = 'found' | 'probable' | 'not_found'

export interface ListedTrack {
  disc: number
  number: string
  title: string
  artist: string
  lengthMs?: number
  matches: { trackId: string; state: SongState }[]
}

export interface TrackList {
  musicbrainzId: string
  editionId?: string
  editions: Edition[]
  tracks: ListedTrack[]
  songs: { trackId: string; name: string; state: SongState }[]
}

export interface AlbumGroup {
  spotifyAlbumId: string
  albumName: string
  artistName: string
  tracks: TrackMatch[]
  candidates: AlbumCandidate[]
  selectedCandidateId?: string
  skipped?: boolean
  lastSearch?: { mode: SearchMode; found: number }
}

export interface ImportResult {
  tracks: TrackMatch[]
  albumGroups: AlbumGroup[]
  skippedCount: number
}

export interface LidarrRootFolder {
  id: number
  name: string
  path: string
  accessible: boolean
  freeSpace?: number
}

export interface LidarrQualityProfile {
  id: number
  name: string
}

export interface LidarrMetadataProfile {
  id: number
  name: string
}

export interface LidarrOptions {
  rootFolders: LidarrRootFolder[]
  qualityProfiles: LidarrQualityProfile[]
  metadataProfiles: LidarrMetadataProfile[]
}

export interface LidarrOptionSelection {
  rootFolderId: number
  qualityProfileId: number
  metadataProfileId: number
}

export type AlbumRequestStatus =
  | 'pending'
  | 'adding_artist'
  | 'waiting_for_lidarr'
  | 'searching'
  | 'search_unknown'
  | 'downloading'
  | 'importing'
  | 'needs_attention'
  | 'completed'
  | 'not_found'
  | 'failed'
  | 'needs_approval'

export type AlbumRequestStep =
  | 'queued'
  | 'adding_artist'
  | 'waiting_for_artist'
  | 'monitoring'
  | 'ready_to_search'
  | 'searching'
  | 'done'

export interface AlbumRequest {
  musicbrainzId: string
  albumName: string
  artistName: string
  artistMbId: string
  status: AlbumRequestStatus
  step: AlbumRequestStep
  addArtist?: {
    rootFolderPath: string
    qualityProfileId: number
    metadataProfileId: number
  }
  approvedArtistId?: number
  approvedExisting?: boolean
  artistAdded?: boolean
  monitorStarted?: boolean
  lidarrArtistId?: number
  lidarrAlbumId?: number
  searchCommandId?: number
  searchCompletedAt?: string
  seenInQueue?: boolean
  trackFileCount?: number
  totalTrackCount?: number
  message?: string
  readError?: string
}

export type LidarrCheckState = 'downloaded' | 'downloading' | 'problem' | 'partial' | 'not_downloaded' | 'unknown'

export interface LidarrCheck {
  groupId: string
  musicbrainzId: string
  state: LidarrCheckState
  files?: number
  total?: number
  message?: string
}

export interface BridgeOverview {
  playlistId: string
  playlistName: string
  active: boolean
  busy: boolean
  trackCount: number
  matchedCount: number
  openAlbumCount: number
  requestCount: number
  completedCount: number
  attentionCount: number
  synced: boolean
}

export interface SessionView {
  playlistId?: string
  busyPlaylist?: string
  awaitingNavidrome?: boolean
  playlistName: string
  lidarrOptions?: LidarrOptionSelection
  skippedCount?: number
  matches: TrackMatch[]
  albumGroups: AlbumGroup[]
  requestedAlbums: AlbumRequest[]
  confirmedAt?: string
  requesting: boolean
  syncing: boolean
  requestError?: string
  navidromePlaylistId?: string
}

export interface Approvals {
  unmonitoredArtists: number[]
  existingAlbums: string[]
}

export type PlanAction =
  | 'already_complete'
  | 'already_downloading'
  | 'search_existing'
  | 'add_artist_and_search'
  | 'blocked'

export interface NamedId {
  id: number
  name: string
}

export interface PlannedAlbum {
  musicbrainzId: string
  albumName: string
  artistName: string
  artistMbId?: string
  groupIds: string[]
  action: PlanAction
  reason?: string
  alreadyRequested: boolean
  lidarrArtistId?: number
  lidarrAlbumId?: number
  artistUnmonitored: boolean
  albumMonitoredIncomplete: boolean
  metadataProfile?: NamedId & { source: 'artist' | 'selected' }
  trackFileCount?: number
  totalTrackCount?: number
  queueStatus?: AlbumRequestStatus
  queueMessage?: string
}

export interface PlannedArtist {
  artistMbId: string
  artistName: string
  rootFolder: { id: number; path: string }
  qualityProfile: NamedId
  metadataProfile: NamedId
}

export interface ConfirmSummary {
  planId: string
  albums: PlannedAlbum[]
  artistsToAdd: PlannedArtist[]
  unmonitoredArtists: { lidarrArtistId: number; artistName: string; musicbrainzIds: string[] }[]
  existingAlbums: { musicbrainzId: string; albumName: string; artistName: string; lidarrAlbumId: number }[]
  warnings: string[]
  matchedCount: number
  undecidedCount: number
  rejectedCount: number
  skippedGroupCount: number
}

export interface PreviewSong {
  id: string
  title: string
  artist: string
  count: number
}

export type SyncApproval = 'recreate' | 'shrink' | 'removeManual' | 'createAnyway'

export type SyncApprovals = Partial<Record<SyncApproval, boolean>>

export interface SyncPreview {
  previewId: string
  mode: 'create' | 'update'
  playlistId?: string
  playlistName: string
  toAdd: PreviewSong[]
  toRemove: PreviewSong[]
  toKeep: PreviewSong[]
  addCount: number
  removeCount: number
  keepCount: number
  shrinkCount: number
  orderChanged: boolean
  manualRemovals: PreviewSong[]
  missingTracks: SpotifyTrack[]
  undecidedTracks: SpotifyTrack[]
  requiredApprovals: SyncApproval[]
  blocked?: string
  warnings: string[]
}

export interface SyncResult {
  status: 'synced' | 'unchanged'
  playlistId: string
  playlistName: string
  totalTracks: number
  matchedTracks: number
  missingTracks: SpotifyTrack[]
  droppedSongs: PreviewSong[]
  warnings: string[]
}
