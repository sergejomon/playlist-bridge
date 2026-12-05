import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import {
  ApiError,
  confirmRequests,
  connect,
  decideMatch,
  getLidarrPage,
  searchAlbums,
  getStatus,
  getSession,
  previewSync,
  runSync,
  saveLidarrOptions,
} from '../client/src/api/client'
import { conflictPreview, conflictSummary } from '../client/src/logic/errors'
import { confirmSummary, syncPreview } from './client-fixtures'

interface Sent {
  url: string
  init: RequestInit | undefined
}

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('API client with a mocked fetch', () => {
  let sent: Sent[]
  let reply: Response

  beforeEach(() => {
    sent = []
    reply = jsonResponse(200, {})
    vi.stubGlobal('fetch', async (url: string, init?: RequestInit) => {
      sent.push({ url, init })
      return reply.clone()
    })
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('sends a GET without a body or content type', async () => {
    reply = jsonResponse(200, { configured: false, demo: false, hasSession: false, hasLidarr: false, hasNavidrome: false, hasSpotify: false, spotifyConnected: false, connected: false })
    const status = await getStatus()
    expect(status.connected).toBe(false)
    expect(sent[0].url).toBe('/api/status')
    expect(sent[0].init?.method).toBe('GET')
    expect(sent[0].init?.body).toBeUndefined()
    expect(sent[0].init?.headers).toBeUndefined()
  })

  it('sends JSON for a demo connect', async () => {
    await connect({ demo: true })
    expect(sent[0].url).toBe('/api/connect')
    expect(sent[0].init?.method).toBe('POST')
    expect(sent[0].init?.headers).toEqual({ 'Content-Type': 'application/json' })
    expect(JSON.parse(String(sent[0].init?.body))).toEqual({ demo: true })
  })

  it('returns null for a missing session', async () => {
    reply = jsonResponse(200, null)
    expect(await getSession()).toBeNull()
  })

  it('posts the decision of a doubtful match', async () => {
    reply = jsonResponse(200, { matches: [], albumGroups: [] })
    await decideMatch(4, false)
    expect(sent[0].url).toBe('/api/match-decision')
    expect(JSON.parse(String(sent[0].init?.body))).toEqual({ position: 4, accepted: false })
  })

  it('posts a search by artist and by MusicBrainz ID', async () => {
    await searchAlbums('alb', { mode: 'artist' })
    await searchAlbums('alb', { mode: 'mbid', mbid: 'abc' })
    expect(sent.map((s) => JSON.parse(String(s.init?.body)))).toEqual([
      { groupId: 'alb', mode: 'artist' },
      { groupId: 'alb', mode: 'mbid', mbid: 'abc' },
    ])
  })

  it('asks for the Lidarr page of the open playlist', async () => {
    reply = jsonResponse(200, { playlistId: 'pl-1' })
    await getSession()
    reply = jsonResponse(200, { url: 'https://lidarr/album/x' })
    expect(await getLidarrPage('alb')).toEqual({ url: 'https://lidarr/album/x' })
    expect(sent[1].url).toBe('/api/lidarr-page')
    expect(sent[1].init?.method).toBe('POST')
    expect(sent[1].init?.headers).toEqual({ 'Content-Type': 'application/json', 'X-Playlist-Id': 'pl-1' })
    expect(JSON.parse(String(sent[1].init?.body))).toEqual({ groupId: 'alb' })
  })

  it('posts the confirm plan and approvals and reads the accepted requests', async () => {
    reply = jsonResponse(202, { requests: [] })
    const accepted = await confirmRequests('plan-1', { unmonitoredArtists: [7], existingAlbums: ['mb-2'] })
    expect(accepted).toEqual({ requests: [] })
    expect(JSON.parse(String(sent[0].init?.body))).toEqual({
      planId: 'plan-1',
      approvals: { unmonitoredArtists: [7], existingAlbums: ['mb-2'] },
    })
  })

  it('posts the chosen Lidarr options', async () => {
    await saveLidarrOptions({ rootFolderId: 1, qualityProfileId: 2, metadataProfileId: 3 })
    expect(sent[0].url).toBe('/api/lidarr/options')
    expect(JSON.parse(String(sent[0].init?.body))).toEqual({ rootFolderId: 1, qualityProfileId: 2, metadataProfileId: 3 })
  })

  it('posts the preview id and approvals to sync', async () => {
    reply = jsonResponse(200, { status: 'synced' })
    await runSync('preview-1', { shrink: true })
    expect(JSON.parse(String(sent[0].init?.body))).toEqual({ previewId: 'preview-1', approvals: { shrink: true } })
  })

  it('keeps the status and the body of an API error', async () => {
    const summary = confirmSummary({ planId: 'new-plan' })
    reply = jsonResponse(409, { error: 'The plan changed. Review the new summary and confirm again.', summary })
    const error = await confirmRequests('old-plan', { unmonitoredArtists: [], existingAlbums: [] }).catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    if (!(error instanceof ApiError)) {
      return
    }
    expect(error.status).toBe(409)
    expect(error.message).toBe('The plan changed. Review the new summary and confirm again.')
    expect(conflictSummary(error)).toEqual(summary)
  })

  it('gives a 409 preview from a sync refusal', async () => {
    const preview = syncPreview({ previewId: 'fresh' })
    reply = jsonResponse(409, { error: 'The preview changed.', preview })
    const error = await runSync('stale', {}).catch((e: unknown) => e)
    expect(conflictPreview(error)).toEqual(preview)
  })

  it('uses a plain message when the error body is not JSON', async () => {
    reply = new Response('<html>oops</html>', { status: 502 })
    const error = await previewSync().catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    if (error instanceof ApiError) {
      expect(error.status).toBe(502)
      expect(error.body).toBeUndefined()
      expect(error.message).toBe('Request failed: 502')
    }
  })
})
