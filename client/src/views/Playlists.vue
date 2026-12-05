<template>
  <div>
    <h2>Select a Playlist</h2>

    <p v-if="loading" class="muted">Loading playlists...</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <section v-if="bridges.length > 0" class="panel" aria-labelledby="bridges-heading">
      <h3 id="bridges-heading" class="panel-title">Your playlists in this app</h3>
      <div v-for="b in bridges" :key="b.playlistId" class="panel">
        <strong>{{ b.playlistName }}</strong>
        <span v-if="b.active" class="badge badge-neutral" style="margin-left: 0.5rem">Open now</span>
        <p>{{ b.matchedCount }} of {{ b.trackCount }} songs in Navidrome<template v-if="b.synced">, synced before</template></p>
        <p class="muted">{{ bridgeState(b) }}</p>
        <button type="button" :disabled="busy" @click="open(b)">Open</button>
        <button type="button" class="secondary" :disabled="busy || b.busy" :aria-label="'Import again ' + b.playlistName" @click="doImport(b.playlistId, b.playlistName)">
          {{ importingId === b.playlistId ? 'Importing...' : importLabel(b) }}
        </button>
        <button type="button" class="secondary" :disabled="busy || b.busy" @click="remove(b)">Remove</button>
      </div>
      <button type="button" class="secondary" :disabled="busy || refreshing" @click="refresh">{{ refreshing ? 'Refreshing...' : 'Refresh' }}</button>
    </section>

    <div v-if="!loading && playlists.length === 0 && !error" class="muted">
      No playlists found. Make sure Spotify is connected on the Setup page.
    </div>

    <div class="table-wrap" v-if="playlists.length > 0">
      <table>
        <caption class="muted" style="text-align: left; padding: 0.5rem 0">Spotify playlists</caption>
        <thead>
          <tr>
            <th scope="col">Playlist</th>
            <th scope="col">Tracks</th>
            <th scope="col"><span class="muted">Action</span></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="pl in playlists" :key="pl.id">
            <td><strong>{{ pl.name }}</strong></td>
            <td>{{ pl.trackCount }}</td>
            <td>
              <button type="button" :disabled="busy || bridgeFor(pl.id)?.busy" @click="doImport(pl.id, pl.name)">
                {{ importingId === pl.id ? 'Importing...' : importLabel(bridgeFor(pl.id)) }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <p v-if="bridges.length > 0 && !loading" class="muted">
      Each playlist keeps its own choices and downloads. Importing one again keeps them too.
    </p>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getBridges, getPlaylists, importPlaylist, openBridge, refreshBridges, removeBridge } from '../api/client'
import { errorMessage } from '../logic/errors'
import { bridgeState, importLabel, nextScreen, removeWarning } from '../logic/playlists'
import { refreshStatus } from '../state/status'
import type { BridgeOverview, SpotifyPlaylist } from '../types'

const router = useRouter()
const playlists = ref<SpotifyPlaylist[]>([])
const loading = ref(true)
const error = ref('')
const busy = ref(false)
const importingId = ref('')
const bridges = ref<BridgeOverview[]>([])
const refreshing = ref(false)

onMounted(async () => {
  await refreshStatus()
  try {
    bridges.value = await getBridges()
  } catch (e) {
    error.value = errorMessage(e)
  }
  if (bridges.value.some((b) => b.requestCount > 0)) {
    void refresh()
  }
  try {
    playlists.value = await getPlaylists()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loading.value = false
  }
})

function bridgeFor(id: string): BridgeOverview | undefined {
  return bridges.value.find((b) => b.playlistId === id)
}

async function refresh(): Promise<void> {
  refreshing.value = true
  try {
    bridges.value = await refreshBridges()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    refreshing.value = false
  }
}

async function open(bridge: BridgeOverview): Promise<void> {
  busy.value = true
  error.value = ''
  try {
    await openBridge(bridge.playlistId)
    await router.push(nextScreen(bridge))
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

async function remove(bridge: BridgeOverview): Promise<void> {
  if (!window.confirm(removeWarning(bridge.playlistName))) {
    return
  }
  busy.value = true
  error.value = ''
  try {
    bridges.value = await removeBridge(bridge.playlistId)
    await refreshStatus()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

async function doImport(id: string, name: string): Promise<void> {
  busy.value = true
  importingId.value = id
  error.value = ''
  try {
    await importPlaylist(id, name)
    await router.push('/review')
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
    importingId.value = ''
  }
}
</script>
