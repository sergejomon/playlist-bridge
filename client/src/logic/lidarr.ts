export interface PageTab {
  opener: unknown
  location: { replace(url: string): void }
  close(): void
}

export async function openInNewTab(load: () => Promise<string>, open: () => PageTab | null): Promise<string | undefined> {
  const tab = open()
  if (tab) {
    tab.opener = null
  }
  try {
    const url = await load()
    if (!tab) {
      return url
    }
    tab.location.replace(url)
    return undefined
  } catch (error) {
    tab?.close()
    throw error
  }
}
