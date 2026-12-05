import { readFileSync } from 'node:fs'
import { describe, it, expect } from 'vitest'
import config from '../client/vite.config'
import manifest from '../package.json'

describe('development setup', () => {
  it('runs only the Vite client with npm run dev', () => {
    expect(manifest.scripts.dev).toBe('npm run dev:client')
    expect(manifest.scripts['dev:client']).toBe('vite --config client/vite.config.ts')
  })

  it('keeps the port the backend accepts as an origin and proxies the API to Quarkus', () => {
    expect(config.server).toEqual({
      port: 5173,
      strictPort: true,
      proxy: { '/api': 'http://127.0.0.1:8080' },
    })
  })

  it('leaves port 5173 to npm run dev while quarkus:dev runs', () => {
    const properties = readFileSync(new URL('../backend/src/main/resources/application.properties', import.meta.url), 'utf8')
    expect(properties.split('\n')).toContain('%dev.quarkus.quinoa=false')
    expect(properties).not.toContain('quarkus.quinoa.dev-server')
  })
})
