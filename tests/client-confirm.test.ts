import { describe, it, expect } from 'vitest'
import {
  SAVE_OPTIONS_FIRST,
  albumApprovalText,
  artistApprovalText,
  buildApprovals,
  canConfirm,
  canSendConfirm,
  confirmLabel,
  emptyTicks,
  hasBlockedAlbum,
  initialChoice,
  isApproved,
  nothingToRequest,
  optionSelection,
  optionsOutdated,
  sameOptions,
  searchCount,
  willSearch,
  type ApprovalTicks,
} from '../client/src/logic/confirm'
import { conflictSummary, errorMessage } from '../client/src/logic/errors'
import { isConfirmSummary, isSyncPreview } from '../client/src/logic/guards'
import { ApiError } from '../client/src/api/client'
import { confirmSummary, plannedAlbum, syncPreview } from './client-fixtures'

function ticks(artists: number[] = [], albums: string[] = []): ApprovalTicks {
  return { artistIds: new Set(artists), albumIds: new Set(albums) }
}

describe('confirm approvals', () => {
  it('requires an artist tick for an unmonitored artist', () => {
    const album = plannedAlbum({ action: 'search_existing', artistUnmonitored: true, lidarrArtistId: 7 })
    expect(isApproved(album, ticks())).toBe(false)
    expect(isApproved(album, ticks([7]))).toBe(true)
    expect(isApproved(album, ticks([8]))).toBe(false)
  })

  it('requires an album tick for an existing incomplete album', () => {
    const album = plannedAlbum({ action: 'search_existing', albumMonitoredIncomplete: true })
    expect(isApproved(album, ticks())).toBe(false)
    expect(isApproved(album, ticks([], ['mb-1']))).toBe(true)
  })

  it('counts only albums that will really be searched', () => {
    const summary = confirmSummary({
      albums: [
        plannedAlbum({ musicbrainzId: 'a', action: 'add_artist_and_search' }),
        plannedAlbum({ musicbrainzId: 'b', action: 'search_existing', artistUnmonitored: true, lidarrArtistId: 3 }),
        plannedAlbum({ musicbrainzId: 'c', action: 'already_complete' }),
        plannedAlbum({ musicbrainzId: 'd', action: 'search_existing', alreadyRequested: true }),
        plannedAlbum({ musicbrainzId: 'e', action: 'blocked', reason: 'x' }),
      ],
    })
    expect(willSearch(summary.albums[0], ticks())).toBe(true)
    expect(searchCount(summary, ticks())).toBe(1)
    expect(searchCount(summary, ticks([3]))).toBe(2)
  })

  it('sends only the ticks that exist in the summary', () => {
    const summary = confirmSummary({
      unmonitoredArtists: [{ lidarrArtistId: 3, artistName: 'A', musicbrainzIds: ['b'] }],
      existingAlbums: [{ musicbrainzId: 'b', albumName: 'B', artistName: 'A', lidarrAlbumId: 5 }],
    })
    expect(buildApprovals(summary, ticks([3, 9], ['b', 'zz']))).toEqual({
      unmonitoredArtists: [3],
      existingAlbums: ['b'],
    })
    expect(buildApprovals(summary, emptyTicks())).toEqual({ unmonitoredArtists: [], existingAlbums: [] })
  })

  it('writes plain approval texts that say what an unticked box means', () => {
    expect(artistApprovalText('Pink Floyd')).toContain('Without this tick')
    expect(albumApprovalText('The Wall', 'Pink Floyd')).toContain('this album is not requested')
  })

  it('says that an unmonitored artist stays unmonitored and the chosen albums need the tick', () => {
    expect(artistApprovalText('Pink Floyd')).toBe(
      'Pink Floyd is not monitored in Lidarr, and stays unmonitored. Tick to search for the chosen album anyway. Without this tick, the chosen albums of this artist are not requested.',
    )
  })

  it('says that Lidarr already wants an existing album', () => {
    const text = albumApprovalText('The Wall', 'Pink Floyd')
    expect(text).toContain('Lidarr already wants this album and may already be looking for it')
    expect(text).toContain('Without this tick, this album is not requested')
  })
})

describe('options against the shown summary', () => {
  const saved = { rootFolderId: 1, qualityProfileId: 2, metadataProfileId: 3 }

  it('compares two selections field by field', () => {
    expect(sameOptions(saved, { ...saved })).toBe(true)
    expect(sameOptions(undefined, undefined)).toBe(true)
    expect(sameOptions(saved, undefined)).toBe(false)
    expect(sameOptions(saved, { ...saved, rootFolderId: 9 })).toBe(false)
    expect(sameOptions(saved, { ...saved, qualityProfileId: 9 })).toBe(false)
    expect(sameOptions(saved, { ...saved, metadataProfileId: 9 })).toBe(false)
  })

  it('is outdated when the chosen options differ from the summary options', () => {
    expect(optionsOutdated(initialChoice(saved), saved)).toBe(false)
    expect(optionsOutdated({ ...initialChoice(saved), qualityProfileId: 9 }, saved)).toBe(true)
    expect(optionsOutdated({ rootFolderId: 1, qualityProfileId: 2 }, saved)).toBe(true)
    expect(optionsOutdated({}, undefined)).toBe(false)
    expect(optionsOutdated({}, saved)).toBe(true)
  })

  it('disables Confirm while the chosen options differ, and says to save them', () => {
    const summary = confirmSummary()
    expect(canSendConfirm(summary, false, initialChoice(saved), saved)).toBe(true)
    expect(canSendConfirm(summary, false, { ...initialChoice(saved), rootFolderId: 9 }, saved)).toBe(false)
    expect(canSendConfirm(summary, false, initialChoice(saved), undefined)).toBe(false)
    expect(SAVE_OPTIONS_FIRST).toContain('Save the options first')
  })

  it('still respects busy and a missing summary', () => {
    expect(canSendConfirm(confirmSummary(), true, initialChoice(saved), saved)).toBe(false)
    expect(canSendConfirm(null, false, initialChoice(saved), saved)).toBe(false)
  })
})

describe('confirm button', () => {
  it('is disabled when an open album is blocked', () => {
    const summary = confirmSummary({ albums: [plannedAlbum({ action: 'blocked', reason: 'folder' })] })
    expect(hasBlockedAlbum(summary)).toBe(true)
    expect(canConfirm(summary, false)).toBe(false)
  })

  it('ignores a blocked album that is already requested', () => {
    const summary = confirmSummary({
      albums: [plannedAlbum({ action: 'blocked', alreadyRequested: true }), plannedAlbum({ musicbrainzId: 'x' })],
    })
    expect(hasBlockedAlbum(summary)).toBe(false)
    expect(canConfirm(summary, false)).toBe(true)
  })

  it('is disabled while a request runs, without a summary, or with nothing to request', () => {
    expect(canConfirm(confirmSummary(), true)).toBe(false)
    expect(canConfirm(null, false)).toBe(false)
    expect(canConfirm(confirmSummary({ albums: [plannedAlbum({ alreadyRequested: true })] }), false)).toBe(false)
    expect(nothingToRequest(confirmSummary({ albums: [] }))).toBe(true)
  })

  it('says how many albums will be searched', () => {
    expect(confirmLabel(1)).toBe('Confirm and search 1 album')
    expect(confirmLabel(3)).toBe('Confirm and search 3 albums')
  })
})

describe('options', () => {
  it('starts from the saved options and only forms a selection when all three are set', () => {
    expect(initialChoice(undefined)).toEqual({})
    const saved = { rootFolderId: 1, qualityProfileId: 2, metadataProfileId: 3 }
    expect(optionSelection(initialChoice(saved))).toEqual(saved)
    expect(optionSelection({ rootFolderId: 1, qualityProfileId: 2 })).toBeUndefined()
  })
})

describe('error bodies', () => {
  it('reads a new summary from a 409 response', () => {
    const summary = confirmSummary({ planId: 'new' })
    const error = new ApiError(409, 'The plan changed.', { error: 'The plan changed.', summary })
    expect(conflictSummary(error)).toEqual(summary)
  })

  it('ignores a summary on other statuses or malformed bodies', () => {
    expect(conflictSummary(new ApiError(400, 'x', { summary: confirmSummary() }))).toBeUndefined()
    expect(conflictSummary(new ApiError(409, 'busy', { error: 'busy' }))).toBeUndefined()
    expect(conflictSummary(new ApiError(409, 'x', { summary: { planId: 1 } }))).toBeUndefined()
    expect(conflictSummary(new Error('plain'))).toBeUndefined()
  })

  it('keeps the server message when there is one', () => {
    expect(errorMessage(new ApiError(409, 'busy message', null))).toBe('busy message')
    expect(errorMessage('not an error')).toBe('Something went wrong. Try again.')
  })

  it('recognises the summary and preview shapes', () => {
    expect(isConfirmSummary(confirmSummary())).toBe(true)
    expect(isConfirmSummary({ planId: 'x' })).toBe(false)
    expect(isSyncPreview(syncPreview())).toBe(true)
    expect(isSyncPreview(null)).toBe(false)
  })
})
