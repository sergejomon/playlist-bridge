import { describe, it, expect } from 'vitest'
import {
  canRefreshByHand,
  canResume,
  canRetrySearch,
  keepPollingAfterError,
  needsApprovalLink,
  needsPolling,
  retryWarning,
} from '../client/src/logic/progress'
import { createPoller, type PollTimers } from '../client/src/logic/poller'
import { fileCountLabel, requestStatusLabel, requestStepLabel } from '../client/src/logic/labels'
import { albumRequest } from './client-fixtures'

describe('request polling', () => {
  it('keeps polling while a request is unfinished or a run is active', () => {
    expect(needsPolling([albumRequest({ status: 'completed', step: 'done' })], false)).toBe(false)
    expect(needsPolling([albumRequest({ status: 'downloading', step: 'done' })], false)).toBe(true)
    expect(needsPolling([albumRequest({ status: 'completed', step: 'monitoring' })], false)).toBe(true)
    expect(needsPolling([], true)).toBe(true)
    expect(needsPolling([], false)).toBe(false)
  })

  it('keeps polling after a failed poll while the last known requests are unfinished or a run was active', () => {
    expect(keepPollingAfterError([albumRequest({ status: 'downloading', step: 'done' })], false)).toBe(true)
    expect(keepPollingAfterError([], true)).toBe(true)
    expect(keepPollingAfterError([albumRequest({ status: 'completed', step: 'done' })], false)).toBe(false)
    expect(keepPollingAfterError([], false)).toBe(false)
  })

  it('offers a manual refresh only when polling is off', () => {
    expect(canRefreshByHand([], false)).toBe(true)
    expect(canRefreshByHand([albumRequest({ status: 'completed', step: 'done' })], false)).toBe(true)
    expect(canRefreshByHand([albumRequest({ status: 'downloading', step: 'done' })], false)).toBe(false)
    expect(canRefreshByHand([], true)).toBe(false)
  })

  it('stops polling for terminal states that need a person', () => {
    for (const status of ['needs_approval', 'search_unknown', 'not_found', 'failed', 'needs_attention'] as const) {
      expect(needsPolling([albumRequest({ status, step: 'done' })], false)).toBe(false)
    }
  })
})

describe('resume and retry', () => {
  it('offers Resume only when a request is not done and nothing runs', () => {
    expect(canResume([albumRequest({ step: 'queued' })], false)).toBe(true)
    expect(canResume([albumRequest({ step: 'queued' })], true)).toBe(false)
    expect(canResume([albumRequest({ step: 'done' })], false)).toBe(false)
    expect(canResume([albumRequest({ step: 'searching' })], false)).toBe(false)
  })

  it('offers a retry only for not_found, failed and search_unknown that are done', () => {
    expect(canRetrySearch(albumRequest({ status: 'not_found', step: 'done' }))).toBe(true)
    expect(canRetrySearch(albumRequest({ status: 'failed', step: 'done' }))).toBe(true)
    expect(canRetrySearch(albumRequest({ status: 'search_unknown', step: 'done' }))).toBe(true)
    expect(canRetrySearch(albumRequest({ status: 'completed', step: 'done' }))).toBe(false)
    expect(canRetrySearch(albumRequest({ status: 'failed', step: 'monitoring' }))).toBe(false)
  })

  it('asks first only for search_unknown', () => {
    expect(retryWarning(albumRequest({ status: 'search_unknown', albumName: 'The Wall' }))).toContain('"The Wall"')
    expect(retryWarning(albumRequest({ status: 'failed' }))).toBeUndefined()
  })

  it('links a needs_approval album to Confirm', () => {
    expect(needsApprovalLink(albumRequest({ status: 'needs_approval' }))).toBe(true)
    expect(needsApprovalLink(albumRequest({ status: 'pending' }))).toBe(false)
  })
})

describe('request labels', () => {
  it('writes every status and step in plain words', () => {
    expect(requestStatusLabel('search_unknown')).toBe('Unknown whether the search started')
    expect(requestStatusLabel('needs_approval')).toBe('Needs your approval')
    expect(requestStepLabel('ready_to_search')).toBe('Ready to search')
  })

  it('counts existing files only when both numbers are known', () => {
    expect(fileCountLabel({ trackFileCount: 3, totalTrackCount: 10 })).toBe('3 of 10 files exist')
    expect(fileCountLabel({ trackFileCount: 3 })).toBeUndefined()
  })
})

interface Scheduled {
  callback: () => void
  ms: number
  handle: number
}

function fakeTimers(): { timers: PollTimers; scheduled: Scheduled[]; cleared: unknown[] } {
  const scheduled: Scheduled[] = []
  const cleared: unknown[] = []
  let next = 1
  const timers: PollTimers = {
    set: (callback, ms) => {
      const handle = next++
      scheduled.push({ callback, ms, handle })
      return handle
    },
    clear: (handle) => {
      cleared.push(handle)
      const index = scheduled.findIndex((s) => s.handle === handle)
      if (index !== -1) {
        scheduled.splice(index, 1)
      }
    },
  }
  return { timers, scheduled, cleared }
}

function flush(): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, 0))
}

describe('poller', () => {
  it('polls at once, then again after the interval while the task asks for it', async () => {
    const { timers, scheduled } = fakeTimers()
    let calls = 0
    const poller = createPoller(async () => {
      calls++
      return calls < 3
    }, 5000, timers)

    poller.start()
    await flush()
    expect(calls).toBe(1)
    expect(scheduled).toHaveLength(1)
    expect(scheduled[0].ms).toBe(5000)

    scheduled.shift()!.callback()
    await flush()
    expect(calls).toBe(2)
    expect(scheduled).toHaveLength(1)

    scheduled.shift()!.callback()
    await flush()
    expect(calls).toBe(3)
    expect(scheduled).toHaveLength(0)
  })

  it('never runs two polls at once', async () => {
    const { timers, scheduled } = fakeTimers()
    let active = 0
    let maxActive = 0
    let calls = 0
    const releases: (() => void)[] = []
    const poller = createPoller(() => {
      calls++
      active++
      maxActive = Math.max(maxActive, active)
      return new Promise<boolean>((resolve) => {
        releases.push(() => {
          active--
          resolve(true)
        })
      })
    }, 5000, timers)

    poller.start()
    poller.start()
    poller.start()
    expect(calls).toBe(1)
    releases.shift()!()
    await flush()
    expect(calls).toBe(2)
    expect(scheduled).toHaveLength(0)
    releases.shift()!()
    await flush()
    expect(maxActive).toBe(1)
    expect(scheduled).toHaveLength(1)
  })

  it('stops when the task reports nothing left to poll, and starts again on request', async () => {
    const { timers, scheduled } = fakeTimers()
    let calls = 0
    const poller = createPoller(async () => {
      calls++
      return false
    }, 5000, timers)

    poller.start()
    await flush()
    expect(scheduled).toHaveLength(0)
    poller.start()
    await flush()
    expect(calls).toBe(2)
  })

  it('stops on leaving the screen and drops a poll that was in flight', async () => {
    const { timers, scheduled, cleared } = fakeTimers()
    let finish: (value: boolean) => void = () => {}
    let calls = 0
    const poller = createPoller(() => {
      calls++
      return new Promise<boolean>((resolve) => {
        finish = resolve
      })
    }, 5000, timers)

    poller.start()
    poller.stop()
    finish(true)
    await flush()
    expect(scheduled).toHaveLength(0)
    expect(cleared).toHaveLength(0)
    expect(calls).toBe(1)
  })

  it('stops after an error instead of looping', async () => {
    const { timers, scheduled } = fakeTimers()
    const poller = createPoller(async () => {
      throw new Error('network')
    }, 5000, timers)

    poller.start()
    await flush()
    expect(scheduled).toHaveLength(0)
  })
})
