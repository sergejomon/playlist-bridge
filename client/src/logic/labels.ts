import type {
  AlbumCandidate,
  AlbumRequest,
  AlbumRequestStatus,
  AlbumRequestStep,
  Confidence,
  PlanAction,
  SyncApproval,
  SyncPreview,
  TrackMatch,
} from '../types'

const CONFIDENCE_LABELS: Record<Confidence, string> = {
  exact: 'Exact match',
  high: 'Good match',
  low: 'Doubtful match',
  none: 'No match',
}

const REQUEST_STATUS_LABELS: Record<AlbumRequestStatus, string> = {
  pending: 'Waiting to start',
  adding_artist: 'Adding the artist to Lidarr',
  waiting_for_lidarr: 'Waiting for Lidarr',
  searching: 'Lidarr is searching',
  search_unknown: 'Unknown whether the search started',
  downloading: 'Downloading',
  importing: 'Importing the files',
  needs_attention: 'Needs attention in Lidarr',
  completed: 'Complete',
  not_found: 'Not found by the search',
  failed: 'Failed',
  needs_approval: 'Needs your approval',
}

const REQUEST_STEP_LABELS: Record<AlbumRequestStep, string> = {
  queued: 'Queued',
  adding_artist: 'Adding the artist',
  waiting_for_artist: 'Waiting for the artist',
  monitoring: 'Turning on monitoring',
  ready_to_search: 'Ready to search',
  searching: 'Searching',
  done: 'Done',
}

const PLAN_ACTION_LABELS: Record<PlanAction, string> = {
  already_complete: 'Already complete in Lidarr. Nothing is searched.',
  already_downloading: 'Already downloading in Lidarr. Nothing is searched again.',
  search_existing: 'Lidarr searches for this album.',
  add_artist_and_search: 'The artist is added to Lidarr, then Lidarr searches for this album.',
  blocked: 'Blocked. Resolve the reason or skip this album.',
}

const SYNC_APPROVAL_LABELS: Record<SyncApproval, string> = {
  recreate: 'Create a new playlist, because the playlist made earlier no longer exists in Navidrome',
  shrink: 'Allow the playlist to become shorter',
  removeManual: 'Allow songs that were added outside this app to be removed',
  createAnyway: 'Create the playlist even though an earlier creation is not confirmed',
}

export function confidenceLabel(confidence: Confidence): string {
  return CONFIDENCE_LABELS[confidence]
}

export function requestStatusLabel(status: AlbumRequestStatus): string {
  return REQUEST_STATUS_LABELS[status]
}

export function requestStepLabel(step: AlbumRequestStep): string {
  return REQUEST_STEP_LABELS[step]
}

export function planActionLabel(action: PlanAction): string {
  return PLAN_ACTION_LABELS[action]
}

export function syncApprovalLabel(approval: SyncApproval): string {
  return SYNC_APPROVAL_LABELS[approval]
}

export function syncModeLabel(preview: Pick<SyncPreview, 'mode'>): string {
  return preview.mode === 'create' ? 'A new playlist will be created in Navidrome' : 'The existing playlist in Navidrome will be updated'
}

export function candidateTypeLabel(candidate: AlbumCandidate): string {
  const parts = [candidate.type ?? 'Unknown type', ...(candidate.secondaryTypes ?? [])]
  return parts.join(' + ')
}

export function candidateYearLabel(candidate: AlbumCandidate): string {
  return candidate.year === undefined ? 'Year unknown' : String(candidate.year)
}

export function fileCountLabel(request: Pick<AlbumRequest, 'trackFileCount' | 'totalTrackCount'>): string | undefined {
  if (request.trackFileCount === undefined || request.totalTrackCount === undefined) {
    return undefined
  }
  return `${request.trackFileCount} of ${request.totalTrackCount} files exist`
}

export function matchTitle(match: TrackMatch): string {
  return `${match.spotifyTrack.name} - ${match.spotifyTrack.artists.join(', ')}`
}

export function navidromeTitle(match: TrackMatch): string {
  const song = match.navidromeMatch
  return song ? `${song.title} - ${song.artist}` : 'No song in Navidrome'
}

export function formatDuration(ms: number): string {
  const seconds = Math.round(ms / 1000)
  const minutes = Math.floor(seconds / 60)
  return `${minutes}:${(seconds % 60).toString().padStart(2, '0')}`
}
