<template>
  <div>
    <h2>Progress</h2>

    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="requestError" class="error" role="alert">The last run stopped: {{ requestError }}</p>
    <p v-if="requesting" class="muted" role="status">Requests are being sent to Lidarr...</p>

    <div v-if="!hasSession && !loading">
      <p class="muted">No playlist is imported yet.</p>
      <router-link to="/playlists">Go to Playlists</router-link>
    </div>

    <div v-if="hasSession">
      <p v-if="requests.length === 0" class="muted">No album requests yet. Confirm the albums first.</p>

      <div class="table-wrap" v-else>
        <table>
          <thead>
            <tr>
              <th scope="col">Album</th>
              <th scope="col">Artist</th>
              <th scope="col">Status</th>
              <th scope="col">Step</th>
              <th scope="col">Files</th>
              <th scope="col">Details</th>
              <th scope="col"><span class="muted">Action</span></th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in requests" :key="r.musicbrainzId">
              <td>{{ r.albumName }}</td>
              <td>{{ r.artistName }}</td>
              <td><span class="badge badge-neutral">{{ requestStatusLabel(r.status) }}</span></td>
              <td>{{ requestStepLabel(r.step) }}</td>
              <td>{{ fileCountLabel(r) ?? '-' }}</td>
              <td>
                <span v-if="r.message">{{ r.message }}</span>
                <span v-if="r.readError" class="error"><br />Could not read: {{ r.readError }}</span>
                <span v-if="needsApprovalLink(r)"><br /><router-link to="/confirm">Confirm again to approve</router-link></span>
              </td>
              <td>
                <button
                  v-if="canRetrySearch(r)"
                  type="button"
                  class="secondary"
                  :disabled="busy"
                  @click="retry(r)"
                >Retry search</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div style="margin-top: 1rem">
        <button v-if="canResume(requests, requesting)" type="button" :disabled="busy" @click="resume">
          {{ busy ? 'Resuming...' : 'Resume' }}
        </button>
        <button v-if="canRefreshByHand(requests, requesting)" type="button" class="secondary" :disabled="busy" @click="refresh">Refresh</button>
        <router-link to="/sync">Go to Sync</router-link>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { getRequestStatus, getSession, resumeRequests, retrySearch } from '../api/client'
import { errorMessage } from '../logic/errors'
import { fileCountLabel, requestStatusLabel, requestStepLabel } from '../logic/labels'
import { canRefreshByHand, canResume, canRetrySearch, keepPollingAfterError, needsApprovalLink, needsPolling, retryWarning } from '../logic/progress'
import { createPoller } from '../logic/poller'
import type { AlbumRequest } from '../types'

const POLL_INTERVAL_MS = 5000

const loading = ref(true)
const hasSession = ref(false)
const busy = ref(false)
const requesting = ref(false)
const requestError = ref('')
const error = ref('')
const requests = ref<AlbumRequest[]>([])

async function tick(): Promise<boolean> {
  try {
    const session = await getSession()
    hasSession.value = session !== null
    if (session === null) {
      requests.value = []
      requesting.value = false
      requestError.value = ''
      return false
    }
    requesting.value = session.requesting
    requestError.value = session.requestError ?? ''
    requests.value = await getRequestStatus()
    error.value = ''
    return needsPolling(requests.value, requesting.value)
  } catch (e) {
    error.value = errorMessage(e)
    return keepPollingAfterError(requests.value, requesting.value)
  } finally {
    loading.value = false
  }
}

const poller = createPoller(tick, POLL_INTERVAL_MS, {
  set: (callback, ms) => window.setTimeout(callback, ms),
  clear: (handle) => window.clearTimeout(handle as number),
})

onMounted(() => {
  poller.start()
})

onUnmounted(() => {
  poller.stop()
})

function refresh(): void {
  error.value = ''
  poller.start()
}

async function resume(): Promise<void> {
  busy.value = true
  error.value = ''
  try {
    const accepted = await resumeRequests()
    requests.value = accepted.requests
    poller.start()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

async function retry(request: AlbumRequest): Promise<void> {
  const warning = retryWarning(request)
  if (warning !== undefined && !window.confirm(warning)) {
    return
  }
  busy.value = true
  error.value = ''
  try {
    const accepted = await retrySearch(request.musicbrainzId)
    requests.value = accepted.requests
    poller.start()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}
</script>
