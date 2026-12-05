import type { ConfirmSummary, SyncPreview } from '../types'

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

export function isConfirmSummary(value: unknown): value is ConfirmSummary {
  return isRecord(value)
    && typeof value.planId === 'string'
    && Array.isArray(value.albums)
    && Array.isArray(value.artistsToAdd)
    && Array.isArray(value.unmonitoredArtists)
    && Array.isArray(value.existingAlbums)
    && Array.isArray(value.warnings)
}

export function isSyncPreview(value: unknown): value is SyncPreview {
  return isRecord(value)
    && typeof value.previewId === 'string'
    && Array.isArray(value.toAdd)
    && Array.isArray(value.toRemove)
    && Array.isArray(value.toKeep)
    && Array.isArray(value.manualRemovals)
    && Array.isArray(value.missingTracks)
    && Array.isArray(value.undecidedTracks)
    && Array.isArray(value.requiredApprovals)
    && Array.isArray(value.warnings)
}
