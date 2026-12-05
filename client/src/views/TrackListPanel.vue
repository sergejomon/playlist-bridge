<template>
  <div class="panel" style="margin: 0.5rem 0">
    <p v-if="loading" role="status">Loading songs...</p>
    <p v-if="error" class="error" role="alert">{{ error }} <button type="button" class="secondary" @click="load(undefined)">Try again</button></p>
    <template v-if="list">
      <p v-if="list.tracks.length === 0" class="warning">MusicBrainz has no song list for this release.</p>
      <div v-if="list.editions.length > 1" class="field">
        <label :for="'edition-' + uid">Version</label>
        <select :id="'edition-' + uid" :value="list.editionId" :disabled="loading || disabled" @change="load(($event.target as HTMLSelectElement).value)">
          <option v-for="e in list.editions" :key="e.id" :value="e.id">{{ editionLabel(e) }}</option>
        </select>
        <p class="muted">Lidarr may download a different version.</p>
      </div>
      <ul class="plain">
        <li v-for="s in list.songs" :key="s.trackId" :class="stateClass(s.state)">{{ songStateLabel(s.state) }}: {{ s.name }}</li>
      </ul>
      <div v-if="list.tracks.length > 0" class="table-wrap">
        <table>
          <thead><tr><th scope="col">#</th><th scope="col">Song</th><th scope="col">Length</th><th scope="col">Your playlist</th></tr></thead>
          <tbody>
            <tr v-for="(t, index) in list.tracks" :key="index" :class="{ highlighted: t.matches.length > 0 }">
              <td>{{ t.disc }}-{{ t.number }}</td>
              <td>{{ t.title }} <span class="muted">- {{ t.artist }}</span></td>
              <td>{{ t.lengthMs === undefined ? '' : formatDuration(t.lengthMs) }}</td>
              <td>{{ t.matches.length > 0 ? songStateLabel(trackState(t)) : '' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { loadTrackList } from '../api/client'
import { errorMessage } from '../logic/errors'
import { formatDuration } from '../logic/labels'
import { editionLabel, songStateLabel, trackState } from '../logic/review'
import type { SongState, TrackList } from '../types'

const props = defineProps<{ groupId: string; musicbrainzId: string; disabled: boolean }>()
const emit = defineEmits<{ loaded: [list: TrackList] }>()
const uid = `${props.groupId}-${props.musicbrainzId}`
const loading = ref(false)
const error = ref('')
const list = ref<TrackList | null>(null)

onMounted(() => load(undefined))

function stateClass(state: SongState): string {
  if (state === 'found') {
    return 'success'
  }
  return state === 'probable' ? 'warning' : 'muted'
}

async function load(editionId: string | undefined): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    const loaded = await loadTrackList(props.groupId, props.musicbrainzId, editionId)
    list.value = loaded
    emit('loaded', loaded)
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loading.value = false
  }
}
</script>
