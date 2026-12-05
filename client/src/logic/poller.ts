export interface PollTimers {
  set: (callback: () => void, ms: number) => unknown
  clear: (handle: unknown) => void
}

export interface Poller {
  start: () => void
  stop: () => void
}

export function createPoller(task: () => Promise<boolean>, intervalMs: number, timers: PollTimers): Poller {
  let wanted = false
  let busy = false
  let startRequested = false
  let handle: unknown

  const clearTimer = (): void => {
    if (handle !== undefined) {
      timers.clear(handle)
      handle = undefined
    }
  }

  const cycle = async (): Promise<void> => {
    clearTimer()
    busy = true
    startRequested = false
    let again = false
    try {
      again = await task()
    } catch {
      again = false
    }
    busy = false
    if (!wanted) {
      return
    }
    if (startRequested) {
      void cycle()
      return
    }
    if (again) {
      handle = timers.set(() => {
        void cycle()
      }, intervalMs)
      return
    }
    wanted = false
  }

  return {
    start(): void {
      wanted = true
      if (busy) {
        startRequested = true
        return
      }
      if (handle === undefined) {
        void cycle()
      }
    },
    stop(): void {
      wanted = false
      startRequested = false
      clearTimer()
    },
  }
}
