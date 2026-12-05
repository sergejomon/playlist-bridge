import type { AlbumCandidate, AlbumGroup, Edition, LidarrCheck, ListedTrack, SearchRequest, SongState, SpotifyTrack, TrackMatch } from '../types'

export type Decision = 'accepted' | 'rejected' | 'undecided'

export type GroupState = 'skipped' | 'chosen' | 'open'

export function isDoubtful(match: TrackMatch): boolean {
  return match.doubtful === true
}

export function decisionOf(match: TrackMatch): Decision {
  if (match.userAccepted === true) {
    return 'accepted'
  }
  if (match.userAccepted === false) {
    return 'rejected'
  }
  return 'undecided'
}

export function isMatched(match: TrackMatch): boolean {
  return match.confidence !== 'none'
    && match.navidromeMatch !== undefined
    && (!isDoubtful(match) || match.userAccepted === true)
}

export function decisionLabel(decision: Decision): string {
  if (decision === 'accepted') {
    return 'Accepted'
  }
  return decision === 'rejected' ? 'Rejected' : 'Undecided'
}

export function groupLabel(group: AlbumGroup): string {
  return `${group.albumName} by ${group.artistName}`
}

export function groupState(group: AlbumGroup): GroupState {
  if (group.skipped === true) {
    return 'skipped'
  }
  return group.selectedCandidateId === undefined ? 'open' : 'chosen'
}

export function canContinueReview(groups: AlbumGroup[]): boolean {
  return groups.every((g) => groupState(g) !== 'open')
}

export function offerSyncDirectly(groups: AlbumGroup[]): boolean {
  return groups.every((g) => groupState(g) === 'skipped')
}

export function openGroups(groups: AlbumGroup[]): AlbumGroup[] {
  return groups.filter((g) => groupState(g) === 'open')
}

export function skipUnresolvedLabel(count: number): string {
  return count === 1 ? 'Skip 1 unresolved album and continue' : `Skip all ${count} unresolved albums and continue`
}

export interface Coverage {
  found: SpotifyTrack[]
  probable: SpotifyTrack[]
  notFound: SpotifyTrack[]
}

export function coverageOf(group: AlbumGroup, candidate: AlbumCandidate): Coverage {
  const ids = new Set(candidate.matchedTrackIds)
  const tracks = group.tracks.map((t) => t.spotifyTrack)
  const likely = new Set(candidate.probableTrackIds ?? [])
  return {
    found: tracks.filter((t) => ids.has(t.id)),
    probable: tracks.filter((t) => !ids.has(t.id) && likely.has(t.id)),
    notFound: tracks.filter((t) => !ids.has(t.id) && !likely.has(t.id)),
  }
}

export function songNames(tracks: SpotifyTrack[]): string {
  return tracks.map((t) => t.name).join(', ')
}

export function isSharedCredit(candidate: AlbumCandidate): boolean {
  return isRequestable(candidate) && candidate.artistMbId === undefined
}

export function isRequestable(candidate: AlbumCandidate): boolean {
  return candidate.artist !== 'Various Artists'
}

export function visibleCandidates(group: AlbumGroup, expanded: boolean): AlbumCandidate[] {
  const chosen = group.candidates.filter((c) => c.musicbrainzId === group.selectedCandidateId)
  return expanded || chosen.length === 0 ? group.candidates : chosen
}

export function canCollapse(group: AlbumGroup): boolean {
  return group.candidates.length > 1 && group.candidates.some((c) => c.musicbrainzId === group.selectedCandidateId)
}

export function otherReleasesLabel(group: AlbumGroup, expanded: boolean): string {
  if (expanded) {
    return 'Hide other releases'
  }
  const count = group.candidates.length - 1
  return count === 1 ? 'Show 1 other release' : `Show ${count} other releases`
}

export function checkFor(group: AlbumGroup, checks: LidarrCheck[]): LidarrCheck | undefined {
  return checks.find((c) => c.groupId === group.spotifyAlbumId && c.musicbrainzId === group.selectedCandidateId)
}

export function checkLabel(check: LidarrCheck): string {
  const count = check.total === undefined || check.files === undefined ? '' : ` (${check.files} of ${check.total} files)`
  const labels: Record<LidarrCheck['state'], string> = {
    downloaded: `Downloaded, waiting for Navidrome${count}`,
    downloading: `Downloading${count}`,
    problem: `The download has a problem${count}`,
    partial: `Partly downloaded${count}`,
    not_downloaded: 'Not downloaded',
    unknown: 'Could not be checked',
  }
  return check.message ? `${labels[check.state]}: ${check.message}` : labels[check.state]
}

export function rematchText(added: number): string {
  if (added <= 0) {
    return 'No new songs in Navidrome.'
  }
  return added === 1 ? '1 new song found in Navidrome.' : `${added} new songs found in Navidrome.`
}

export interface SearchForm {
  trackId: string
  artist: string
  title: string
  album: string
}

export function searchForm(group: AlbumGroup, trackId = ''): SearchForm {
  const tracks = group.tracks.map((t) => t.spotifyTrack)
  const song = tracks.find((t) => t.id === trackId) ?? tracks[0]
  return { trackId: song?.id ?? '', artist: song?.artists[0] ?? group.artistName, title: song?.name ?? '', album: group.albumName }
}

export function canSearchForm(mode: 'song' | 'album', form: SearchForm): boolean {
  return (mode === 'song' ? form.title : form.album).trim() !== ''
}

export function editedSearch(mode: 'song' | 'album', form: SearchForm): SearchRequest {
  return mode === 'song'
    ? { mode, trackId: form.trackId, artist: form.artist.trim(), title: form.title.trim() }
    : { mode, artist: form.artist.trim(), album: form.album.trim() }
}

export function referenceSearch(text: string): SearchRequest {
  return { mode: 'mbid', mbid: text.trim() }
}

export function canSearchReference(text: string | undefined): boolean {
  return (text ?? '').trim() !== ''
}

export function foundNothing(group: AlbumGroup): boolean {
  return group.lastSearch?.found === 0
}

export function searchOutcome(group: AlbumGroup): string {
  if (!foundNothing(group)) {
    return ''
  }
  return group.candidates.length === 0
    ? 'No release found. Try another search, or edit it.'
    : 'The last search found nothing new. The earlier results are still listed.'
}

export function songStateLabel(state: SongState): string {
  if (state === 'found') {
    return 'Found'
  }
  return state === 'probable' ? 'Probably found' : 'Not found'
}

export function trackState(track: ListedTrack): SongState {
  if (track.matches.some((m) => m.state === 'found')) {
    return 'found'
  }
  return track.matches.length > 0 ? 'probable' : 'not_found'
}

export function editionLabel(edition: Edition): string {
  const songs = edition.trackCount === undefined ? undefined : `${edition.trackCount} songs`
  const status = edition.official ? undefined : 'not official'
  return [edition.title, edition.date ?? 'date unknown', edition.country, edition.format, songs, status]
    .filter((part) => part !== undefined)
    .join(', ')
}

export function searchTargets(groups: AlbumGroup[]): string[] {
  return openGroups(groups)
    .filter((g) => g.candidates.length === 0 && !foundNothing(g))
    .map((g) => g.spotifyAlbumId)
}

export function skippedNotice(count: number): string {
  if (count === 0) {
    return ''
  }
  return count === 1 ? '1 entry that cannot be copied' : `${count} entries that cannot be copied`
}

export function candidateCoverage(group: AlbumGroup, candidate: AlbumCandidate): string {
  const { found, probable } = coverageOf(group, candidate)
  const sure = `${found.length} of ${group.tracks.length} songs`
  return probable.length === 0 ? sure : `${sure}, ${probable.length} probable`
}

export interface SequenceFailure {
  id: string
  error: unknown
}

export interface SequenceResult {
  completed: string[]
  failures: SequenceFailure[]
  stopped: boolean
}

export interface SequenceOptions {
  shouldStop?: () => boolean
  isFatal?: (error: unknown) => boolean
  maxFailuresInARow?: number
}

export async function runInSequence(
  ids: string[],
  action: (id: string, index: number) => Promise<unknown>,
  options: SequenceOptions = {},
): Promise<SequenceResult> {
  const completed: string[] = []
  const failures: SequenceFailure[] = []
  const limit = options.maxFailuresInARow ?? 2
  let inARow = 0
  for (const [index, id] of ids.entries()) {
    if (options.shouldStop?.()) {
      return { completed, failures, stopped: true }
    }
    try {
      await action(id, index)
      completed.push(id)
      inARow = 0
    } catch (error) {
      failures.push({ id, error })
      inARow++
      if (options.isFatal?.(error) || inARow >= limit) {
        return { completed, failures, stopped: index < ids.length - 1 }
      }
    }
  }
  return { completed, failures, stopped: false }
}
