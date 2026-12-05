import { ApiError } from '../api/client'
import type { ConfirmSummary, SyncPreview } from '../types'
import { isConfirmSummary, isSyncPreview } from './guards'

export function errorMessage(error: unknown): string {
  if (error instanceof Error && error.message !== '') {
    return error.message
  }
  return 'Something went wrong. Try again.'
}

export function conflictSummary(error: unknown): ConfirmSummary | undefined {
  if (!(error instanceof ApiError) || error.status !== 409) {
    return undefined
  }
  const body = error.body
  if (typeof body === 'object' && body !== null && 'summary' in body && isConfirmSummary(body.summary)) {
    return body.summary
  }
  return undefined
}

export function conflictPreview(error: unknown): SyncPreview | undefined {
  if (!(error instanceof ApiError) || error.status !== 409) {
    return undefined
  }
  const body = error.body
  if (typeof body === 'object' && body !== null && 'preview' in body && isSyncPreview(body.preview)) {
    return body.preview
  }
  return undefined
}
