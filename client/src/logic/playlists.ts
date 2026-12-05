import type { BridgeOverview } from '../types'

export function removeWarning(name: string): string {
  return `Remove "${name}" from this app? Its choices and request history are lost. Lidarr downloads and the Navidrome playlist stay.`
}

export function importLabel(bridge: BridgeOverview | undefined): string {
  return bridge ? 'Import again' : 'Import'
}

export function bridgeState(bridge: BridgeOverview): string {
  if (bridge.busy) {
    return 'Working now'
  }
  if (bridge.requestCount === 0) {
    return bridge.openAlbumCount > 0 ? `${bridge.openAlbumCount} albums to choose` : 'Nothing requested yet'
  }
  const running = bridge.requestCount - bridge.completedCount - bridge.attentionCount
  const parts = [`${bridge.completedCount} of ${bridge.requestCount} albums downloaded`]
  if (running > 0) {
    parts.push(`${running} in progress`)
  }
  if (bridge.attentionCount > 0) {
    parts.push(`${bridge.attentionCount} need attention`)
  }
  return parts.join(', ')
}

export function nextScreen(bridge: BridgeOverview): string {
  return bridge.requestCount > 0 ? '/progress' : '/review'
}
