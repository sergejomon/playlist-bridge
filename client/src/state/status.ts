import { ref } from 'vue'
import { getStatus } from '../api/client'
import type { AppStatus } from '../types'

export const appStatus = ref<AppStatus | null>(null)

export async function refreshStatus(): Promise<void> {
  try {
    appStatus.value = await getStatus()
  } catch {
    appStatus.value = null
  }
}
