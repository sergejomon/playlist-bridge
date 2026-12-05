import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { ApiError, createToken, getTokens, revokeToken } from '../client/src/api/client'
import {
  TOKEN_NAME_PLACEHOLDER,
  copyText,
  dateLabel,
  isTokenName,
  lastUseLabel,
  revokeWarning,
} from '../client/src/logic/tokens'

interface Sent {
  url: string
  init: RequestInit | undefined
}

describe('token calls with a mocked fetch', () => {
  let sent: Sent[]
  let status: number
  let reply: unknown

  beforeEach(() => {
    sent = []
    status = 200
    reply = {}
    vi.stubGlobal('fetch', async (url: string, init?: RequestInit) => {
      sent.push({ url, init })
      return new Response(JSON.stringify(reply), { status, headers: { 'Content-Type': 'application/json' } })
    })
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('reads the list', async () => {
    reply = [{ id: 't-1', name: 'Cadence', createdAt: '2026-12-05T10:00:00.000Z' }]
    expect(await getTokens()).toEqual(reply)
    expect(sent[0].url).toBe('/api/tokens')
    expect(sent[0].init?.method).toBe('GET')
  })

  it('posts the name and reads the new token', async () => {
    reply = { id: 't-1', token: 'pb_secret' }
    expect(await createToken('Cadence')).toEqual(reply)
    expect(sent[0].url).toBe('/api/tokens')
    expect(sent[0].init?.method).toBe('POST')
    expect(JSON.parse(String(sent[0].init?.body))).toEqual({ name: 'Cadence' })
  })

  it('revokes with a DELETE without a body', async () => {
    reply = { ok: true }
    await revokeToken('a/b')
    expect(sent[0].url).toBe('/api/tokens/a%2Fb')
    expect(sent[0].init?.method).toBe('DELETE')
    expect(sent[0].init?.body).toBeUndefined()
    expect(sent[0].init?.headers).toBeUndefined()
  })

  it('keeps the message of a refusal', async () => {
    status = 400
    reply = { error: 'name must be 1 to 60 characters' }
    const error = await createToken('').catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).message).toBe('name must be 1 to 60 characters')
  })
})

describe('token page rules', () => {
  it('suggests Cadence as the name', () => {
    expect(TOKEN_NAME_PLACEHOLDER).toBe('Cadence')
  })

  it('allows names of 1 to 60 characters', () => {
    expect(isTokenName('')).toBe(false)
    expect(isTokenName('   ')).toBe(false)
    expect(isTokenName('a')).toBe(true)
    expect(isTokenName(` ${'a'.repeat(60)} `)).toBe(true)
    expect(isTokenName('a'.repeat(61))).toBe(false)
    expect(isTokenName('\u{1F3B5}'.repeat(60))).toBe(true)
  })

  it('writes the creation date and the last use', () => {
    const value = '2026-12-05T10:00:00.000Z'
    expect(dateLabel(value)).toBe(new Date(value).toLocaleString())
    expect(dateLabel('unreadable')).toBe('unreadable')
    expect(lastUseLabel(value)).toBe(dateLabel(value))
    expect(lastUseLabel(undefined)).toBe('Never used')
  })

  it('names the token before it is revoked', () => {
    expect(revokeWarning('Phone')).toContain('"Phone"')
  })

  it('copies the token and reports when that is not possible', async () => {
    const copied: string[] = []
    const clipboard = { writeText: async (text: string) => { copied.push(text) } }
    expect(await copyText('pb_secret', clipboard)).toBe(true)
    expect(copied).toEqual(['pb_secret'])
    expect(await copyText('pb_secret', undefined)).toBe(false)
    expect(await copyText('pb_secret', { writeText: () => Promise.reject(new Error('denied')) })).toBe(false)
  })
})
