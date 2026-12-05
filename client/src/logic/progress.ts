import type { AlbumRequest, AlbumRequestStatus } from '../types'

const TERMINAL_STATUSES: AlbumRequestStatus[] = [
  'completed',
  'not_found',
  'failed',
  'search_unknown',
  'needs_approval',
  'needs_attention',
]

const RETRYABLE_STATUSES: AlbumRequestStatus[] = ['not_found', 'failed', 'search_unknown']

export function isUnfinished(request: AlbumRequest): boolean {
  return request.step !== 'done' || !TERMINAL_STATUSES.includes(request.status)
}

export function needsPolling(requests: AlbumRequest[], requesting: boolean): boolean {
  return requesting || requests.some(isUnfinished)
}

export function keepPollingAfterError(requests: AlbumRequest[], requesting: boolean): boolean {
  return needsPolling(requests, requesting)
}

export function canRefreshByHand(requests: AlbumRequest[], requesting: boolean): boolean {
  return !needsPolling(requests, requesting)
}

export function canResume(requests: AlbumRequest[], requesting: boolean): boolean {
  return !requesting && requests.some((r) => r.step !== 'done' && r.step !== 'searching')
}

export function canRetrySearch(request: AlbumRequest): boolean {
  return request.step === 'done' && RETRYABLE_STATUSES.includes(request.status)
}

export function retryWarning(request: AlbumRequest): string | undefined {
  if (request.status !== 'search_unknown') {
    return undefined
  }
  return `It is unknown whether Lidarr already started a search for "${request.albumName}". Retrying can start a second search. Retry anyway?`
}

export function needsApprovalLink(request: AlbumRequest): boolean {
  return request.status === 'needs_approval'
}
