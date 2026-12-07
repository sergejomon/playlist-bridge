import { describe, it, expect } from 'vitest'
import { canStartSync, missingApprovals, syncRequestBody, syncResultTitle } from '../client/src/logic/sync'
import { syncApprovalLabel, planActionLabel, candidateTypeLabel, candidateYearLabel } from '../client/src/logic/labels'
import { showSpotifyLogin } from '../client/src/logic/setup'
import { bridgeState, importLabel, nextScreen } from '../client/src/logic/playlists'
import type { AppStatus, SyncApproval, SyncResult } from '../client/src/types'
import { bridgeOverview, candidate, syncPreview } from './client-fixtures'

describe('sync gating', () => {
  it('needs every required approval ticked', () => {
    const preview = syncPreview({ requiredApprovals: ['shrink', 'removeManual'] })
    expect(missingApprovals(preview, new Set<SyncApproval>(['shrink']))).toEqual(['removeManual'])
    expect(canStartSync(preview, new Set<SyncApproval>(['shrink']), false)).toBe(false)
    expect(canStartSync(preview, new Set<SyncApproval>(['shrink', 'removeManual']), false)).toBe(true)
  })

  it('stays disabled while blocked, busy, or without a preview', () => {
    expect(canStartSync(syncPreview({ blocked: 'read-only' }), new Set<SyncApproval>(), false)).toBe(false)
    expect(canStartSync(syncPreview(), new Set<SyncApproval>(), true)).toBe(false)
    expect(canStartSync(null, new Set<SyncApproval>(), false)).toBe(false)
    expect(canStartSync(syncPreview(), new Set<SyncApproval>(), false)).toBe(true)
  })

  it('sends only the ticked required approvals as true', () => {
    const preview = syncPreview({ previewId: 'p-9', requiredApprovals: ['recreate', 'shrink'] })
    expect(syncRequestBody(preview, new Set<SyncApproval>(['recreate', 'createAnyway']))).toEqual({
      previewId: 'p-9',
      approvals: { recreate: true },
    })
    expect(syncRequestBody(preview, new Set<SyncApproval>())).toEqual({ previewId: 'p-9', approvals: {} })
  })

  it('titles a result by its status', () => {
    const base: SyncResult = {
      status: 'synced',
      playlistId: 'p',
      playlistName: 'Road Trip',
      totalTracks: 3,
      matchedTracks: 3,
      missingTracks: [],
      droppedSongs: [],
      warnings: [],
    }
    expect(syncResultTitle(base)).toBe('Playlist synced')
    expect(syncResultTitle({ ...base, status: 'unchanged' })).toBe('Playlist already up to date')
  })

  it('writes every approval and action in plain words', () => {
    for (const approval of ['recreate', 'shrink', 'removeManual', 'createAnyway'] as const) {
      expect(syncApprovalLabel(approval).length).toBeGreaterThan(10)
    }
    expect(planActionLabel('blocked')).toContain('Blocked')
    expect(candidateTypeLabel(candidate({ type: 'Album', secondaryTypes: ['Live'] }))).toBe('Album + Live')
    expect(candidateTypeLabel(candidate({ type: undefined }))).toBe('Unknown type')
    expect(candidateYearLabel(candidate({ year: undefined }))).toBe('Year unknown')
  })
})

describe('setup page', () => {
  it('offers the Spotify login only for a real connection that is not logged in', () => {
    const base: AppStatus = {
      configured: true,
      demo: false,
      hasSession: false,
      hasLidarr: true,
      hasNavidrome: true,
      hasSpotify: true,
      spotifyConnected: false,
      connected: true,
      canLeaveDemo: false,
      demoAvailable: false,
      username: 'listener',
    }
    expect(showSpotifyLogin(base)).toBe(true)
    expect(showSpotifyLogin({ ...base, spotifyConnected: true })).toBe(false)
    expect(showSpotifyLogin({ ...base, connected: false })).toBe(false)
    expect(showSpotifyLogin({ ...base, demo: true })).toBe(false)
  })
})

describe('playlists in the app', () => {
  it('says what each playlist is doing', () => {
    expect(bridgeState(bridgeOverview({ busy: true }))).toBe('Working now')
    expect(bridgeState(bridgeOverview({ openAlbumCount: 3 }))).toBe('3 albums to choose')
    expect(bridgeState(bridgeOverview({ requestCount: 6, completedCount: 2, attentionCount: 1 })))
      .toBe('2 of 6 albums downloaded, 3 in progress, 1 need attention')
  })

  it('opens the screen that fits', () => {
    expect(nextScreen(bridgeOverview())).toBe('/review')
    expect(nextScreen(bridgeOverview({ requestCount: 1 }))).toBe('/progress')
    expect(importLabel(undefined)).toBe('Import')
    expect(importLabel(bridgeOverview())).toBe('Import again')
  })
})
