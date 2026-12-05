import { describe, it, expect } from 'vitest'
import { blockedAlbums, groupsToSkip, profileMayHelp } from '../client/src/logic/confirm'
import { confirmSummary, plannedAlbum } from './client-fixtures'

describe('blocked albums', () => {
  it('skips each group of the blocked albums once and no other', () => {
    const summary = confirmSummary({
      albums: [
        plannedAlbum({ action: 'blocked', groupIds: ['a', 'b'] }),
        plannedAlbum({ action: 'search_existing', groupIds: ['c'] }),
        plannedAlbum({ action: 'blocked', groupIds: ['b'] }),
        plannedAlbum({ action: 'blocked', groupIds: ['d'], alreadyRequested: true }),
      ],
    })
    expect(groupsToSkip(blockedAlbums(summary))).toEqual(['a', 'b'])
  })

  it('suggests another profile only when the selected profile blocks an album', () => {
    const reason = 'Metadata profile "Standard" does not allow the secondary type Compilation'
    const planned = (source: 'artist' | 'selected') =>
      confirmSummary({ albums: [plannedAlbum({ action: 'blocked', reason, metadataProfile: { id: 1, name: 'Standard', source } })] })
    expect(profileMayHelp(planned('selected'))).toBe(true)
    expect(profileMayHelp(planned('artist'))).toBe(false)
  })
})
