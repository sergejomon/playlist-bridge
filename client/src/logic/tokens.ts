export const TOKEN_NAME_PLACEHOLDER = 'Cadence'

export const TOKEN_NAME_LENGTH = 60

export const TOKEN_SHOWN_ONCE = 'Copy this token now. It is not shown again.'

export const NO_API_ADDRESS = 'No API address is set on the server.'

export const COPY_FAILED = 'Copying failed. Select the token and copy it yourself.'

export interface ClipboardWriter {
  writeText(text: string): Promise<void>
}

export function isTokenName(name: string): boolean {
  const length = [...name.trim()].length
  return length >= 1 && length <= TOKEN_NAME_LENGTH
}

export function dateLabel(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString()
}

export function lastUseLabel(value: string | undefined): string {
  return value === undefined ? 'Never used' : dateLabel(value)
}

export function revokeWarning(name: string): string {
  return `Revoke "${name}"? The app that uses this token is signed out.`
}

export async function copyText(text: string, clipboard: ClipboardWriter | undefined): Promise<boolean> {
  if (clipboard === undefined) {
    return false
  }
  try {
    await clipboard.writeText(text)
    return true
  } catch {
    return false
  }
}
