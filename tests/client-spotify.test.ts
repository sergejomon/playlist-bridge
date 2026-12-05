import { describe, it, expect, vi, afterEach } from 'vitest'
import { SPOTIFY_CONNECTED_MESSAGE, SPOTIFY_FAILED_MESSAGE, startSpotifyLogin } from '../client/src/logic/spotify'

describe('Spotify pages', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('sends a Cadence user back to Cadence', () => {
    expect(SPOTIFY_CONNECTED_MESSAGE).toBe('Spotify is connected. Return to Cadence.')
  })

  it('says that connecting failed', () => {
    expect(SPOTIFY_FAILED_MESSAGE).toBe('Connecting to Spotify failed. Please try again.')
  })

  it('opens the address the server gives', async () => {
    const requested: string[] = []
    vi.stubGlobal('fetch', async (url: string) => {
      requested.push(url)
      return new Response(JSON.stringify({ url: 'https://spotify.example/login', state: 's' }), { status: 200 })
    })
    const opened: string[] = []
    await startSpotifyLogin((url) => opened.push(url))
    expect(requested).toEqual(['/api/spotify/auth-url'])
    expect(opened).toEqual(['https://spotify.example/login'])
  })

  it('opens nothing when the server refuses', async () => {
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify({ error: 'Not signed in' }), { status: 401 }))
    const opened: string[] = []
    await expect(startSpotifyLogin((url) => opened.push(url))).rejects.toThrow('Not signed in')
    expect(opened).toEqual([])
  })
})
