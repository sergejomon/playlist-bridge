import type {
  Approvals,
  AlbumGroup,
  AppStatus,
  BridgeOverview,
  ApiToken,
  ConfirmSummary,
  CreatedToken,
  DemoConnectBody,
  LidarrCheck,
  LidarrPage,
  ImportResult,
  LidarrOptionSelection,
  LidarrOptions,
  AlbumRequest,
  SearchRequest,
  SessionView,
  SpotifyPlaylist,
  SyncApprovals,
  SyncPreview,
  SyncResult,
  TrackList,
} from '../types'

const BASE = '/api'

type Method = 'GET' | 'POST' | 'DELETE'

export interface AcceptedRequests {
  requests: AlbumRequest[]
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly body: unknown,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

function messageFrom(body: unknown, status: number): string {
  if (typeof body === 'object' && body !== null && 'error' in body && typeof body.error === 'string' && body.error !== '') {
    return body.error
  }
  return `Request failed: ${status}`
}

const PLAYLIST_PATHS = [
  '/search-albums', '/lidarr-page', '/track-list', '/select-album', '/skip-album', '/match-decision', '/confirm-summary', '/confirm',
  '/check-lidarr', '/rematch', '/resume', '/retry-search', '/request-status', '/sync-preview', '/sync',
]

let openPlaylistId: string | undefined

function headersFor(method: Method, path: string, body: unknown): Record<string, string> | undefined {
  const headers: Record<string, string> = {}
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  const playlistCall = PLAYLIST_PATHS.includes(path) || (method === 'POST' && path === '/lidarr/options')
  if (playlistCall && openPlaylistId !== undefined) {
    headers['X-Playlist-Id'] = openPlaylistId
  }
  return Object.keys(headers).length > 0 ? headers : undefined
}

async function request<T>(method: Method, path: string, body?: unknown): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    method,
    headers: headersFor(method, path, body),
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const data: unknown = await res.json().catch(() => undefined)
  if (!res.ok) {
    throw new ApiError(res.status, messageFrom(data, res.status), data)
  }
  return data as T
}

export function getStatus(): Promise<AppStatus> {
  return request<AppStatus>('GET', '/status')
}

export function connect(body: DemoConnectBody): Promise<{ ok: boolean }> {
  return request<{ ok: boolean }>('POST', '/connect', body)
}

export function getTokens(): Promise<ApiToken[]> {
  return request<ApiToken[]>('GET', '/tokens')
}

export function createToken(name: string): Promise<CreatedToken> {
  return request<CreatedToken>('POST', '/tokens', { name })
}

export function revokeToken(id: string): Promise<{ ok: boolean }> {
  return request<{ ok: boolean }>('DELETE', `/tokens/${encodeURIComponent(id)}`)
}

export function leaveDemo(): Promise<{ ok: boolean }> {
  return request<{ ok: boolean }>('POST', '/leave-demo')
}

export function getSpotifyAuthUrl(): Promise<{ url: string; state: string }> {
  return request<{ url: string; state: string }>('GET', '/spotify/auth-url')
}

export function getPlaylists(): Promise<SpotifyPlaylist[]> {
  return request<SpotifyPlaylist[]>('GET', '/playlists')
}

export function importPlaylist(playlistId: string, playlistName: string): Promise<ImportResult> {
  return request<ImportResult>('POST', '/import', { playlistId, playlistName })
}

export async function getSession(): Promise<SessionView | null> {
  const session = await request<SessionView | null>('GET', '/session')
  openPlaylistId = session?.playlistId
  return session
}

export function getBridges(): Promise<BridgeOverview[]> {
  return request<BridgeOverview[]>('GET', '/bridges')
}

export function refreshBridges(): Promise<BridgeOverview[]> {
  return request<BridgeOverview[]>('POST', '/bridges/refresh')
}

export function openBridge(playlistId: string): Promise<BridgeOverview[]> {
  return request<BridgeOverview[]>('POST', '/bridges/open', { playlistId })
}

export function removeBridge(playlistId: string): Promise<BridgeOverview[]> {
  return request<BridgeOverview[]>('POST', '/bridges/remove', { playlistId })
}

export function searchAlbums(groupId: string, search: SearchRequest = { mode: 'auto' }): Promise<AlbumGroup> {
  return request<AlbumGroup>('POST', '/search-albums', { groupId, ...search })
}

export function getLidarrPage(groupId: string): Promise<LidarrPage> {
  return request<LidarrPage>('POST', '/lidarr-page', { groupId })
}

export function loadTrackList(groupId: string, musicbrainzId: string, editionId?: string): Promise<TrackList> {
  return request<TrackList>('POST', '/track-list', { groupId, musicbrainzId, editionId })
}

export function selectAlbum(groupId: string, musicbrainzId: string | null): Promise<AlbumGroup> {
  return request<AlbumGroup>('POST', '/select-album', { groupId, musicbrainzId })
}

export function skipAlbum(groupId: string, skipped: boolean): Promise<AlbumGroup> {
  return request<AlbumGroup>('POST', '/skip-album', { groupId, skipped })
}

export function decideMatch(position: number, accepted: boolean): Promise<{ matches: SessionView['matches']; albumGroups: AlbumGroup[] }> {
  return request<{ matches: SessionView['matches']; albumGroups: AlbumGroup[] }>('POST', '/match-decision', { position, accepted })
}

export function getLidarrOptions(): Promise<LidarrOptions> {
  return request<LidarrOptions>('GET', '/lidarr/options')
}

export function saveLidarrOptions(options: LidarrOptionSelection): Promise<{ ok: boolean }> {
  return request<{ ok: boolean }>('POST', '/lidarr/options', options)
}

export function getConfirmSummary(): Promise<ConfirmSummary> {
  return request<ConfirmSummary>('GET', '/confirm-summary')
}

export function confirmRequests(planId: string, approvals: Approvals): Promise<AcceptedRequests> {
  return request<AcceptedRequests>('POST', '/confirm', { planId, approvals })
}

export function resumeRequests(): Promise<AcceptedRequests> {
  return request<AcceptedRequests>('POST', '/resume')
}

export function retrySearch(musicbrainzId: string): Promise<AcceptedRequests> {
  return request<AcceptedRequests>('POST', '/retry-search', { musicbrainzId })
}

export function getRequestStatus(): Promise<AlbumRequest[]> {
  return request<AlbumRequest[]>('GET', '/request-status')
}

export function checkLidarr(): Promise<LidarrCheck[]> {
  return request<LidarrCheck[]>('POST', '/check-lidarr')
}

export function rematch(): Promise<{ added: number }> {
  return request<{ added: number }>('POST', '/rematch')
}

export function previewSync(): Promise<SyncPreview> {
  return request<SyncPreview>('POST', '/sync-preview')
}

export function runSync(previewId: string, approvals: SyncApprovals): Promise<SyncResult> {
  return request<SyncResult>('POST', '/sync', { previewId, approvals })
}
