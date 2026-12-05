import type {
  Approvals,
  ConfirmSummary,
  LidarrOptionSelection,
  PlannedAlbum,
} from '../types'

export interface OptionChoice {
  rootFolderId?: number
  qualityProfileId?: number
  metadataProfileId?: number
}

export interface ApprovalTicks {
  artistIds: ReadonlySet<number>
  albumIds: ReadonlySet<string>
}

export function emptyTicks(): ApprovalTicks {
  return { artistIds: new Set<number>(), albumIds: new Set<string>() }
}

export function initialChoice(saved: LidarrOptionSelection | undefined): OptionChoice {
  if (!saved) {
    return {}
  }
  return {
    rootFolderId: saved.rootFolderId,
    qualityProfileId: saved.qualityProfileId,
    metadataProfileId: saved.metadataProfileId,
  }
}

export function optionSelection(choice: OptionChoice): LidarrOptionSelection | undefined {
  if (choice.rootFolderId === undefined || choice.qualityProfileId === undefined || choice.metadataProfileId === undefined) {
    return undefined
  }
  return {
    rootFolderId: choice.rootFolderId,
    qualityProfileId: choice.qualityProfileId,
    metadataProfileId: choice.metadataProfileId,
  }
}

export function openAlbums(summary: ConfirmSummary): PlannedAlbum[] {
  return summary.albums.filter((a) => !a.alreadyRequested)
}

export function isApproved(album: PlannedAlbum, ticks: ApprovalTicks): boolean {
  const artistOk = !album.artistUnmonitored
    || (album.lidarrArtistId !== undefined && ticks.artistIds.has(album.lidarrArtistId))
  const albumOk = !album.albumMonitoredIncomplete || ticks.albumIds.has(album.musicbrainzId)
  return artistOk && albumOk
}

export function willSearch(album: PlannedAlbum, ticks: ApprovalTicks): boolean {
  return !album.alreadyRequested
    && (album.action === 'search_existing' || album.action === 'add_artist_and_search')
    && isApproved(album, ticks)
}

export function searchCount(summary: ConfirmSummary, ticks: ApprovalTicks): number {
  return summary.albums.filter((a) => willSearch(a, ticks)).length
}

export function hasBlockedAlbum(summary: ConfirmSummary): boolean {
  return openAlbums(summary).some((a) => a.action === 'blocked')
}

export function blockedAlbums(summary: ConfirmSummary): PlannedAlbum[] {
  return openAlbums(summary).filter((a) => a.action === 'blocked')
}

export function groupsToSkip(albums: PlannedAlbum[]): string[] {
  return [...new Set(albums.flatMap((a) => a.groupIds))]
}

export function profileMayHelp(summary: ConfirmSummary): boolean {
  return blockedAlbums(summary).some((a) => a.metadataProfile?.source === 'selected' && (a.reason ?? '').startsWith('Metadata profile'))
}

export function skipBlockedLabel(count: number): string {
  return count === 1 ? 'Skip 1 blocked album' : `Skip all ${count} blocked albums`
}

export function nothingToRequest(summary: ConfirmSummary): boolean {
  return openAlbums(summary).length === 0
}

export function canConfirm(summary: ConfirmSummary | null, busy: boolean): boolean {
  return summary !== null && !busy && !hasBlockedAlbum(summary) && !nothingToRequest(summary)
}

export function sameOptions(a: LidarrOptionSelection | undefined, b: LidarrOptionSelection | undefined): boolean {
  if (a === undefined || b === undefined) {
    return a === b
  }
  return a.rootFolderId === b.rootFolderId
    && a.qualityProfileId === b.qualityProfileId
    && a.metadataProfileId === b.metadataProfileId
}

export function optionsOutdated(choice: OptionChoice, summaryOptions: LidarrOptionSelection | undefined): boolean {
  return !sameOptions(optionSelection(choice), summaryOptions)
}

export function canSendConfirm(
  summary: ConfirmSummary | null,
  busy: boolean,
  choice: OptionChoice,
  summaryOptions: LidarrOptionSelection | undefined,
): boolean {
  return canConfirm(summary, busy) && !optionsOutdated(choice, summaryOptions)
}

export const SAVE_OPTIONS_FIRST = 'The options differ from the ones this summary uses. Save the options first.'

export function confirmLabel(count: number): string {
  return count === 1 ? 'Confirm and search 1 album' : `Confirm and search ${count} albums`
}

export const CONFIRM_NOTICE = 'Searching can start downloads in Lidarr.'

export function buildApprovals(summary: ConfirmSummary, ticks: ApprovalTicks): Approvals {
  return {
    unmonitoredArtists: summary.unmonitoredArtists
      .map((a) => a.lidarrArtistId)
      .filter((id) => ticks.artistIds.has(id)),
    existingAlbums: summary.existingAlbums
      .map((a) => a.musicbrainzId)
      .filter((id) => ticks.albumIds.has(id)),
  }
}

export function artistApprovalText(artistName: string): string {
  return `${artistName} is not monitored in Lidarr, and stays unmonitored. Tick to search for the chosen album anyway. Without this tick, the chosen albums of this artist are not requested.`
}

export function albumApprovalText(albumName: string, artistName: string): string {
  return `Search for "${albumName}" by ${artistName}. Lidarr already wants this album and may already be looking for it. Without this tick, this album is not requested.`
}
