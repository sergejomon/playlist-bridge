import type { AppStatus } from '../types'

export const DEMO_CONFIRM = 'Open Demo Mode? Your real connection is kept. Use Leave Demo Mode to come back.'

export function showSpotifyLogin(status: AppStatus): boolean {
  return status.connected && !status.demo && !status.spotifyConnected
}

export const DEMO_BANNER = 'Demo Mode: nothing real is changed'
