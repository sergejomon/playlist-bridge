import type { SyncApproval, SyncApprovals, SyncPreview, SyncResult } from '../types'

export const SYNC_RESCAN_NOTICE = 'A sync may be needed again after Navidrome has scanned new files.'

export function missingApprovals(preview: SyncPreview, ticked: ReadonlySet<SyncApproval>): SyncApproval[] {
  return preview.requiredApprovals.filter((approval) => !ticked.has(approval))
}

export function canStartSync(preview: SyncPreview | null, ticked: ReadonlySet<SyncApproval>, busy: boolean): boolean {
  return preview !== null
    && !busy
    && preview.blocked === undefined
    && missingApprovals(preview, ticked).length === 0
}

export function syncRequestBody(preview: SyncPreview, ticked: ReadonlySet<SyncApproval>): { previewId: string; approvals: SyncApprovals } {
  const approvals: SyncApprovals = {}
  for (const approval of preview.requiredApprovals) {
    if (ticked.has(approval)) {
      approvals[approval] = true
    }
  }
  return { previewId: preview.previewId, approvals }
}

export function syncResultTitle(result: SyncResult): string {
  return result.status === 'unchanged' ? 'Playlist already up to date' : 'Playlist synced'
}

export function previewCountsLine(preview: SyncPreview): string {
  return `${preview.addCount} to add, ${preview.removeCount} to remove, ${preview.keepCount} kept`
}
