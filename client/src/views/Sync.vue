<template>
  <div>
    <h2>Sync to Navidrome</h2>

    <p v-if="loading" class="muted">Loading...</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <div v-if="!loading && !hasSession">
      <p class="muted">No playlist is imported yet.</p>
      <router-link to="/playlists">Go to Playlists</router-link>
    </div>

    <div v-if="hasSession">
      <div style="margin-bottom: 1rem">
        <button type="button" :disabled="busy" @click="preview">
          {{ busy && action === 'preview' ? 'Previewing...' : 'Preview' }}
        </button>
      </div>

      <section v-if="current" class="panel" aria-labelledby="preview-heading">
        <h3 id="preview-heading" class="panel-title">Preview: {{ current.playlistName }}</h3>
        <p>{{ syncModeLabel(current) }}.</p>
        <p class="muted">{{ previewCountsLine(current) }}{{ current.orderChanged ? ', and the order changes' : '' }}.</p>
        <p v-if="current.shrinkCount > 0" class="warning">The playlist would shrink by {{ current.shrinkCount }} song(s).</p>

        <p v-if="current.blocked" class="error" role="alert">{{ current.blocked }}</p>

        <div v-if="current.toAdd.length > 0">
          <h4>Songs to add</h4>
          <ul class="plain">
            <li v-for="s in current.toAdd" :key="'add-' + s.id">{{ s.title }} - {{ s.artist }}{{ s.count > 1 ? ` (x${s.count})` : '' }}</li>
          </ul>
        </div>

        <div v-if="current.toRemove.length > 0">
          <h4>Songs to remove</h4>
          <ul class="plain">
            <li v-for="s in current.toRemove" :key="'remove-' + s.id">{{ s.title }} - {{ s.artist }}{{ s.count > 1 ? ` (x${s.count})` : '' }}</li>
          </ul>
        </div>

        <div v-if="current.toKeep.length > 0">
          <h4>Songs kept</h4>
          <p class="muted">{{ current.keepCount }} song(s) stay in the playlist.</p>
        </div>

        <div v-if="current.manualRemovals.length > 0">
          <h4 class="warning">Added outside this app, would be removed</h4>
          <ul class="plain">
            <li v-for="s in current.manualRemovals" :key="'manual-' + s.id">{{ s.title }} - {{ s.artist }}{{ s.count > 1 ? ` (x${s.count})` : '' }}</li>
          </ul>
        </div>

        <div v-if="current.missingTracks.length > 0">
          <h4>Missing songs, left out</h4>
          <ul class="plain">
            <li v-for="t in current.missingTracks" :key="'missing-' + t.id">{{ t.name }} - {{ t.artists.join(', ') }}</li>
          </ul>
        </div>

        <div v-if="current.undecidedTracks.length > 0">
          <h4 class="warning">Undecided songs, left out</h4>
          <ul class="plain">
            <li v-for="t in current.undecidedTracks" :key="'undecided-' + t.id">{{ t.name }} - {{ t.artists.join(', ') }}</li>
          </ul>
        </div>

        <div v-if="current.warnings.length > 0">
          <h4 class="warning">Warnings</h4>
          <ul class="plain">
            <li v-for="(w, index) in current.warnings" :key="index">{{ w }}</li>
          </ul>
        </div>

        <fieldset v-if="current.requiredApprovals.length > 0" style="border: none; margin-top: 1rem">
          <legend class="warning">Approvals required before Sync</legend>
          <div v-for="approval in current.requiredApprovals" :key="approval" class="checkbox-row">
            <input
              :id="'approval-' + approval"
              type="checkbox"
              :checked="ticked.has(approval)"
              :disabled="busy"
              @change="toggle(approval, ($event.target as HTMLInputElement).checked)"
            />
            <label :for="'approval-' + approval" style="color: #e0e0e0; margin: 0">{{ syncApprovalLabel(approval) }}</label>
          </div>
        </fieldset>

        <p v-if="!canSync && !current.blocked && current.requiredApprovals.length > 0" class="muted">
          Tick every approval above to enable Sync.
        </p>
        <button type="button" :disabled="!canSync" @click="sync">
          {{ busy && action === 'sync' ? 'Syncing...' : 'Sync' }}
        </button>
      </section>

      <section v-if="result" class="panel" aria-labelledby="result-heading">
        <h3 id="result-heading" class="success">{{ syncResultTitle(result) }}</h3>
        <p>{{ result.matchedTracks }} of {{ result.totalTracks }} songs are in "{{ result.playlistName }}".</p>

        <div v-if="result.droppedSongs.length > 0">
          <h4 class="warning">Navidrome did not store</h4>
          <ul class="plain">
            <li v-for="s in result.droppedSongs" :key="'dropped-' + s.id">{{ s.title }} - {{ s.artist }}{{ s.count > 1 ? ` (x${s.count})` : '' }}</li>
          </ul>
        </div>

        <div v-if="result.missingTracks.length > 0">
          <h4>Missing songs, left out</h4>
          <ul class="plain">
            <li v-for="t in result.missingTracks" :key="'result-missing-' + t.id">{{ t.name }} - {{ t.artists.join(', ') }}</li>
          </ul>
        </div>

        <div v-if="result.warnings.length > 0">
          <h4 class="warning">Warnings</h4>
          <ul class="plain">
            <li v-for="(w, index) in result.warnings" :key="index">{{ w }}</li>
          </ul>
        </div>

        <p class="muted">{{ SYNC_RESCAN_NOTICE }}</p>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { getSession, previewSync, runSync } from '../api/client'
import { conflictPreview, errorMessage } from '../logic/errors'
import { syncApprovalLabel, syncModeLabel } from '../logic/labels'
import { SYNC_RESCAN_NOTICE, canStartSync, previewCountsLine, syncRequestBody, syncResultTitle } from '../logic/sync'
import type { SyncApproval, SyncPreview, SyncResult } from '../types'

type Action = 'preview' | 'sync' | ''

const loading = ref(true)
const hasSession = ref(false)
const busy = ref(false)
const action = ref<Action>('')
const error = ref('')
const current = ref<SyncPreview | null>(null)
const result = ref<SyncResult | null>(null)
const ticked = ref<ReadonlySet<SyncApproval>>(new Set<SyncApproval>())

const canSync = computed(() => canStartSync(current.value, ticked.value, busy.value))

onMounted(async () => {
  try {
    hasSession.value = (await getSession()) !== null
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loading.value = false
  }
})

function toggle(approval: SyncApproval, on: boolean): void {
  const next = new Set(ticked.value)
  if (on) {
    next.add(approval)
  } else {
    next.delete(approval)
  }
  ticked.value = next
}

function resetTicks(): void {
  ticked.value = new Set<SyncApproval>()
}

async function preview(): Promise<void> {
  busy.value = true
  action.value = 'preview'
  error.value = ''
  result.value = null
  try {
    current.value = await previewSync()
    resetTicks()
  } catch (e) {
    current.value = null
    error.value = errorMessage(e)
  } finally {
    busy.value = false
    action.value = ''
  }
}

async function sync(): Promise<void> {
  const previewNow = current.value
  if (!previewNow || !canSync.value) {
    return
  }
  busy.value = true
  action.value = 'sync'
  error.value = ''
  try {
    const body = syncRequestBody(previewNow, ticked.value)
    result.value = await runSync(body.previewId, body.approvals)
    current.value = null
    resetTicks()
  } catch (e) {
    const fresh = conflictPreview(e)
    if (fresh) {
      current.value = fresh
      resetTicks()
      error.value = `${errorMessage(e)} The preview was updated. Review it and sync again.`
    } else {
      current.value = null
      resetTicks()
      error.value = `${errorMessage(e)} Preview again before you sync.`
    }
  } finally {
    busy.value = false
    action.value = ''
  }
}
</script>
