import { getSpotifyAuthUrl } from '../api/client'

export const SPOTIFY_CONNECTED_MESSAGE = 'Spotify is connected. Return to Cadence.'

export const SPOTIFY_FAILED_MESSAGE = 'Connecting to Spotify failed. Please try again.'

export async function startSpotifyLogin(open: (url: string) => void): Promise<void> {
  const { url } = await getSpotifyAuthUrl()
  open(url)
}
