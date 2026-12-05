import { describe, it, expect } from 'vitest'
import {
  canCollapse,
  canContinueReview,
  checkFor,
  checkLabel,
  rematchText,
  otherReleasesLabel,
  visibleCandidates,
  coverageOf,
  isRequestable,
  isSharedCredit,
  openGroups,
  candidateCoverage,
  decisionLabel,
  decisionOf,
  groupState,
  isDoubtful,
  isMatched,
  offerSyncDirectly,
  runInSequence,
  editedSearch,
  canSearchReference,
  referenceSearch,
  searchForm,
  searchTargets,
  skippedNotice,
} from '../client/src/logic/review'
import { openInNewTab } from '../client/src/logic/lidarr'
import { formatDuration } from '../client/src/logic/labels'
import { albumGroup, candidate, trackMatch } from './client-fixtures'

describe('review decisions', () => {
  it('reports the decision of a doubtful match', () => {
    expect(decisionOf(trackMatch({ doubtful: true }))).toBe('undecided')
    expect(decisionOf(trackMatch({ doubtful: true, userAccepted: true }))).toBe('accepted')
    expect(decisionOf(trackMatch({ doubtful: true, userAccepted: false }))).toBe('rejected')
    expect(decisionLabel('undecided')).toBe('Undecided')
  })

  it('treats a doubtful match as matched only once accepted', () => {
    expect(isDoubtful(trackMatch({ doubtful: true }))).toBe(true)
    expect(isMatched(trackMatch({ confidence: 'exact', navidromeMatch: undefined }))).toBe(false)
    expect(isMatched(trackMatch({ confidence: 'high', doubtful: false, navidromeMatch: songOf() }))).toBe(true)
    expect(isMatched(trackMatch({ confidence: 'low', doubtful: true, navidromeMatch: songOf() }))).toBe(false)
    expect(isMatched(trackMatch({ confidence: 'low', doubtful: true, userAccepted: true, navidromeMatch: songOf() }))).toBe(true)
    expect(isMatched(trackMatch({ confidence: 'low', doubtful: true, userAccepted: false, navidromeMatch: songOf() }))).toBe(false)
  })
})

describe('review album groups', () => {
  it('derives the state of a group', () => {
    expect(groupState(albumGroup())).toBe('open')
    expect(groupState(albumGroup({ selectedCandidateId: 'mb-1' }))).toBe('chosen')
    expect(groupState(albumGroup({ skipped: true }))).toBe('skipped')
  })

  it('allows continuing only when every group is chosen or skipped', () => {
    expect(canContinueReview([])).toBe(true)
    expect(canContinueReview([albumGroup({ selectedCandidateId: 'mb-1' }), albumGroup({ spotifyAlbumId: 'b', skipped: true })])).toBe(true)
    expect(canContinueReview([albumGroup({ selectedCandidateId: 'mb-1' }), albumGroup({ spotifyAlbumId: 'b' })])).toBe(false)
  })

  it('offers Sync directly when no album choice is needed', () => {
    expect(offerSyncDirectly([])).toBe(true)
    expect(offerSyncDirectly([albumGroup({ skipped: true })])).toBe(true)
    expect(offerSyncDirectly([albumGroup()])).toBe(false)
  })

  it('searches only groups that are not skipped, in order', () => {
    const groups = [
      albumGroup({ spotifyAlbumId: 'a' }),
      albumGroup({ spotifyAlbumId: 'b', skipped: true }),
      albumGroup({ spotifyAlbumId: 'c' }),
    ]
    expect(searchTargets(groups)).toEqual(['a', 'c'])
  })

  it('shows how many of the group songs a release covers', () => {
    const group = albumGroup()
    expect(candidateCoverage(group, candidate({ matchedTrackIds: ['st-1'] }))).toBe('1 of 2 songs')
  })
})

describe('runInSequence', () => {
  it('runs each action in order and completes when none fails', async () => {
    const seen: string[] = []
    const result = await runInSequence(['a', 'b'], async (id) => {
      seen.push(id)
    })
    expect(seen).toEqual(['a', 'b'])
    expect(result).toEqual({ completed: ['a', 'b'], failures: [], stopped: false })
  })

  it('continues after one failure and reports it', async () => {
    const failure = new Error('boom')
    const result = await runInSequence(['a', 'b', 'c'], async (id) => {
      if (id === 'b') {
        throw failure
      }
    })
    expect(result).toEqual({ completed: ['a', 'c'], failures: [{ id: 'b', error: failure }], stopped: false })
  })

  it('stops after two failures in a row', async () => {
    const seen: string[] = []
    const result = await runInSequence(['a', 'b', 'c'], async (id) => {
      seen.push(id)
      throw new Error(id)
    })
    expect(seen).toEqual(['a', 'b'])
    expect(result.stopped).toBe(true)
  })

  it('stops at a fatal error', async () => {
    const result = await runInSequence(['a', 'b'], async () => {
      throw new Error('busy')
    }, { isFatal: () => true })
    expect(result.failures).toHaveLength(1)
    expect(result.stopped).toBe(true)
  })

  it('stops between albums when asked', async () => {
    let stop = false
    const result = await runInSequence(['a', 'b'], async () => {
      stop = true
    }, { shouldStop: () => stop })
    expect(result).toEqual({ completed: ['a'], failures: [], stopped: true })
  })
})

describe('unresolved albums and coverage', () => {
  it('searches only open groups without candidates that were not searched in vain', () => {
    const groups = [
      albumGroup({ spotifyAlbumId: 'a' }),
      albumGroup({ spotifyAlbumId: 'b', candidates: [candidate()] }),
      albumGroup({ spotifyAlbumId: 'c', selectedCandidateId: 'mb-1' }),
      albumGroup({ spotifyAlbumId: 'd', lastSearch: { mode: 'auto', found: 0 } }),
    ]
    expect(searchTargets(groups)).toEqual(['a'])
    expect(openGroups(groups).map((g) => g.spotifyAlbumId)).toEqual(['a', 'b', 'd'])
  })

  it('says which songs a release has', () => {
    const coverage = coverageOf(albumGroup(), candidate({ matchedTrackIds: ['st-2'] }))
    expect(coverage.found.map((t) => t.id)).toEqual(['st-2'])
    expect(coverage.notFound.map((t) => t.id)).toEqual(['st-1'])
  })

  it('tells sure from probable songs and sends edited texts', () => {
    const coverage = coverageOf(albumGroup(), candidate({ matchedTrackIds: ['st-1'], probableTrackIds: ['st-1', 'st-2'] }))
    expect(coverage.probable.map((t) => t.id)).toEqual(['st-2'])
    expect(coverage.notFound).toEqual([])
    const form = { ...searchForm(albumGroup(), 'st-2'), artist: ' ', title: ' New ' }
    expect(editedSearch('song', form)).toEqual({ mode: 'song', trackId: 'st-2', artist: '', title: 'New' })
    expect(editedSearch('album', form)).toEqual({ mode: 'album', artist: '', album: 'Album' })
  })

  it('shows only the chosen release until the list is opened', () => {
    const candidates = [candidate({ musicbrainzId: 'a' }), candidate({ musicbrainzId: 'b' })]
    const open = albumGroup({ candidates })
    const chosen = albumGroup({ candidates, selectedCandidateId: 'b' })
    expect(visibleCandidates(open, false)).toHaveLength(2)
    expect(canCollapse(open)).toBe(false)
    expect(visibleCandidates(chosen, false).map((c) => c.musicbrainzId)).toEqual(['b'])
    expect(visibleCandidates(chosen, true)).toHaveLength(2)
    expect(otherReleasesLabel(chosen, false)).toBe('Show 1 other release')
    expect(visibleCandidates(albumGroup({ candidates, selectedCandidateId: 'gone' }), false)).toHaveLength(2)
  })

  it('refuses only Various Artists and marks shared credits', () => {
    expect(isRequestable(candidate({ artist: 'Various Artists', artistMbId: undefined }))).toBe(false)
    expect(isSharedCredit(candidate({ artist: 'A / B', artistMbId: undefined }))).toBe(true)
    expect(isSharedCredit(candidate())).toBe(false)
  })
})

describe('skipped notice', () => {
  it('shows nothing for zero skipped entries', () => {
    expect(skippedNotice(0)).toBe('')
  })

  it('uses the singular for one and the plural for more', () => {
    expect(skippedNotice(1)).toBe('1 entry that cannot be copied')
    expect(skippedNotice(3)).toBe('3 entries that cannot be copied')
  })
})

describe('duration label', () => {
  it('formats milliseconds as minutes and seconds', () => {
    expect(formatDuration(354000)).toBe('5:54')
    expect(formatDuration(61000)).toBe('1:01')
  })
})

function songOf() {
  return {
    id: 's-1',
    title: 'Song',
    artist: 'Artist',
    album: 'Album',
    albumId: 'na-1',
    duration: 200,
    track: 1,
    discNumber: 1,
  }
}

describe('Lidarr check', () => {
  it('belongs to the chosen release only and is shown in plain words', () => {
    const check = { groupId: 'album-1', musicbrainzId: 'mb-1', state: 'downloaded' as const, files: 10, total: 10 }
    expect(checkFor(albumGroup({ selectedCandidateId: 'mb-1' }), [check])).toBe(check)
    expect(checkFor(albumGroup({ selectedCandidateId: 'mb-2' }), [check])).toBeUndefined()
    expect(checkLabel(check)).toBe('Downloaded, waiting for Navidrome (10 of 10 files)')
    expect(checkLabel({ ...check, state: 'unknown', files: undefined, message: 'no answer' })).toBe('Could not be checked: no answer')
    expect([0, 1, 2].map(rematchText)).toEqual(['No new songs in Navidrome.', '1 new song found in Navidrome.', '2 new songs found in Navidrome.'])
  })
})

describe('search by MusicBrainz ID', () => {
  it('sends the trimmed reference', () => {
    expect(referenceSearch('  https://musicbrainz.org/release/x  ')).toEqual({ mode: 'mbid', mbid: 'https://musicbrainz.org/release/x' })
    expect(canSearchReference(undefined)).toBe(false)
    expect(canSearchReference('  ')).toBe(false)
    expect(canSearchReference('x')).toBe(true)
  })
})

describe('opening the Lidarr page', () => {
  function tab() {
    const opened: string[] = []
    const state = { closed: false }
    return {
      opened,
      state,
      page: { opener: 'app' as unknown, location: { replace: (url: string) => { opened.push(url) } }, close: () => { state.closed = true } },
    }
  }

  it('shows the page in a new tab without access to the app', async () => {
    const { page, opened } = tab()
    expect(await openInNewTab(async () => 'https://lidarr/album/x', () => page)).toBeUndefined()
    expect(opened).toEqual(['https://lidarr/album/x'])
    expect(page.opener).toBeNull()
  })

  it('hands the address back when the browser blocks the tab', async () => {
    expect(await openInNewTab(async () => 'https://lidarr/album/x', () => null)).toBe('https://lidarr/album/x')
  })

  it('closes the tab when the address cannot be read', async () => {
    const { page, state } = tab()
    await expect(openInNewTab(async () => { throw new Error('no') }, () => page)).rejects.toThrow('no')
    expect(state.closed).toBe(true)
  })
})
