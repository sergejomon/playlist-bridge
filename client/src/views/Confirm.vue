<template>
  <div>
    <h2>Confirm Requests</h2>

    <p v-if="loading" class="muted">Loading...</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <div v-if="!loading && !hasSession">
      <p class="muted">No playlist is imported yet.</p>
      <router-link to="/playlists">Go to Playlists</router-link>
    </div>

    <div v-if="hasSession">
      <section class="panel" aria-labelledby="options-heading">
        <h3 id="options-heading" class="panel-title">1. Lidarr options</h3>
        <p v-if="!options" class="muted">
          <button type="button" class="secondary" :disabled="busy" @click="loadOptions">Load options from Lidarr</button>
        </p>
        <form v-else @submit.prevent="saveOptions">
          <div class="field">
            <label for="root-folder">Root folder</label>
            <select id="root-folder" v-model="choice.rootFolderId">
              <option :value="undefined" disabled>Choose a root folder</option>
              <option v-for="f in options.rootFolders" :key="f.id" :value="f.id" :disabled="!f.accessible">
                {{ f.path }}{{ f.accessible ? '' : ' (not accessible)' }}
              </option>
            </select>
          </div>
          <div class="field">
            <label for="quality-profile">Quality profile</label>
            <select id="quality-profile" v-model="choice.qualityProfileId">
              <option :value="undefined" disabled>Choose a quality profile</option>
              <option v-for="p in options.qualityProfiles" :key="p.id" :value="p.id">{{ p.name }}</option>
            </select>
          </div>
          <div class="field">
            <label for="metadata-profile">Metadata profile</label>
            <select id="metadata-profile" v-model="choice.metadataProfileId">
              <option :value="undefined" disabled>Choose a metadata profile</option>
              <option v-for="p in options.metadataProfiles" :key="p.id" :value="p.id">{{ p.name }}</option>
            </select>
          </div>
          <button type="submit" :disabled="busy || selection === undefined">Save options and load summary</button>
        </form>
        <button v-if="savedOptions" type="button" class="secondary" :disabled="busy" @click="refreshSummary">Refresh summary</button>
      </section>

      <section v-if="summary" class="panel" aria-labelledby="summary-heading">
        <h3 id="summary-heading" class="panel-title">2. Summary</h3>
        <p class="muted">
          {{ summary.matchedCount }} matched, {{ summary.undecidedCount }} undecided,
          {{ summary.rejectedCount }} rejected, {{ summary.skippedGroupCount }} skipped album{{ summary.skippedGroupCount === 1 ? '' : 's' }}.
        </p>

        <h4>Albums</h4>
        <p v-if="summary.albums.length === 0" class="muted">No albums in this plan.</p>
        <div class="table-wrap" v-else>
          <table>
            <thead>
              <tr>
                <th scope="col">Album</th>
                <th scope="col">Artist</th>
                <th scope="col">What happens</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="a in summary.albums" :key="a.musicbrainzId + a.groupIds.join()">
                <td>{{ a.albumName }}</td>
                <td>{{ a.artistName }}</td>
                <td>
                  <span v-if="a.alreadyRequested" class="muted">Already requested earlier.</span>
                  <template v-else>
                    {{ planActionLabel(a.action) }}
                    <span v-if="a.reason" class="error"><br />{{ a.reason }}</span>
                    <template v-if="a.action === 'blocked'"><br /><button type="button" class="secondary" :disabled="busy || requesting" :aria-label="'Skip ' + a.albumName" @click="skipGroups([a])">Skip</button></template>
                    <span v-if="a.queueMessage" class="muted"><br />{{ a.queueMessage }}</span>
                  </template>
                  <span v-if="fileCountLabel(a)" class="muted"><br />{{ fileCountLabel(a) }}</span>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <div v-if="summary.artistsToAdd.length > 0">
          <h4>Artists to add</h4>
          <ul class="plain">
            <li v-for="artist in summary.artistsToAdd" :key="artist.artistMbId">
              {{ artist.artistName }}: folder {{ artist.rootFolder.path }}, quality {{ artist.qualityProfile.name }},
              metadata {{ artist.metadataProfile.name }}
            </li>
          </ul>
        </div>

        <div v-if="summary.unmonitoredArtists.length > 0">
          <h4>Artists that are not monitored</h4>
          <div v-for="artist in summary.unmonitoredArtists" :key="artist.lidarrArtistId" class="checkbox-row">
            <input
              :id="'artist-' + artist.lidarrArtistId"
              type="checkbox"
              :checked="ticks.artistIds.has(artist.lidarrArtistId)"
              :disabled="busy"
              @change="toggleArtist(artist.lidarrArtistId, ($event.target as HTMLInputElement).checked)"
            />
            <label :for="'artist-' + artist.lidarrArtistId" style="color: #e0e0e0; margin: 0">
              {{ artistApprovalText(artist.artistName) }}
            </label>
          </div>
        </div>

        <div v-if="summary.existingAlbums.length > 0">
          <h4>Albums already in Lidarr</h4>
          <div v-for="album in summary.existingAlbums" :key="album.musicbrainzId" class="checkbox-row">
            <input
              :id="'album-' + album.musicbrainzId"
              type="checkbox"
              :checked="ticks.albumIds.has(album.musicbrainzId)"
              :disabled="busy"
              @change="toggleAlbum(album.musicbrainzId, ($event.target as HTMLInputElement).checked)"
            />
            <label :for="'album-' + album.musicbrainzId" style="color: #e0e0e0; margin: 0">
              {{ albumApprovalText(album.albumName, album.artistName) }}
            </label>
          </div>
        </div>

        <div v-if="summary.warnings.length > 0">
          <h4 class="warning">Warnings</h4>
          <ul class="plain">
            <li v-for="(w, index) in summary.warnings" :key="index">{{ w }}</li>
          </ul>
        </div>

        <div v-if="blocked.length > 0" class="panel unresolved">
          <p class="error">You cannot confirm yet: {{ blocked.length }} album{{ blocked.length === 1 ? ' is' : 's are' }} blocked.</p>
          <p v-if="mayHelp" class="warning">Another metadata profile may unblock some of them. Try that before skipping.</p>
          <button type="button" :disabled="busy || requesting" @click="skipGroups(blocked)">{{ skipBlockedLabel(blocked.length) }}</button>
          <p class="muted">Songs on skipped albums are left out. You can undo a skip on Review.</p>
        </div>
        <p v-if="nothing" class="muted">
          No albums need requesting. <router-link to="/sync">Go to Sync</router-link>
        </p>

        <p v-if="busyPlaylist" class="warning">The app is still working on "{{ busyPlaylist }}". Confirm when it has finished, then click Refresh summary.</p>
        <p v-if="optionsStale" class="error" role="alert">{{ SAVE_OPTIONS_FIRST }}</p>
        <p class="muted" style="margin-top: 1rem">{{ CONFIRM_NOTICE }}</p>
        <button type="button" :disabled="!canSend" @click="sendConfirm">{{ confirmText }}</button>
        <button type="button" class="secondary" :disabled="busy" @click="goReview">Back to Review</button>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { confirmRequests, getConfirmSummary, getLidarrOptions, getSession, saveLidarrOptions, skipAlbum } from '../api/client'
import { conflictSummary, errorMessage } from '../logic/errors'
import {
  CONFIRM_NOTICE,
  SAVE_OPTIONS_FIRST,
  albumApprovalText,
  artistApprovalText,
  buildApprovals,
  canSendConfirm,
  confirmLabel,
  emptyTicks,
  blockedAlbums,
  groupsToSkip,
  profileMayHelp,
  skipBlockedLabel,
  initialChoice,
  nothingToRequest,
  optionSelection,
  optionsOutdated,
  searchCount,
  type ApprovalTicks,
  type OptionChoice,
} from '../logic/confirm'
import { fileCountLabel, planActionLabel } from '../logic/labels'
import type { ConfirmSummary, LidarrOptions, LidarrOptionSelection, PlannedAlbum } from '../types'

const router = useRouter()
const loading = ref(true)
const busy = ref(false)
const error = ref('')
const hasSession = ref(false)
const requesting = ref(false)
const busyPlaylist = ref('')
const options = ref<LidarrOptions | null>(null)
const savedOptions = ref<LidarrOptionSelection | undefined>(undefined)
const summaryOptions = ref<LidarrOptionSelection | undefined>(undefined)
const choice = ref<OptionChoice>({})
const summary = ref<ConfirmSummary | null>(null)
const ticks = ref<ApprovalTicks>(emptyTicks())

const selection = computed(() => optionSelection(choice.value))
const blocked = computed(() => (summary.value ? blockedAlbums(summary.value) : []))
const mayHelp = computed(() => (summary.value ? profileMayHelp(summary.value) : false))
const nothing = computed(() => (summary.value ? nothingToRequest(summary.value) : false))
const count = computed(() => (summary.value ? searchCount(summary.value, ticks.value) : 0))
const canSend = computed(() => canSendConfirm(summary.value, busy.value || requesting.value || busyPlaylist.value !== '', choice.value, summaryOptions.value))
const optionsStale = computed(() => optionsOutdated(choice.value, summaryOptions.value))
const confirmText = computed(() => confirmLabel(count.value))

onMounted(async () => {
  try {
    const session = await getSession()
    hasSession.value = session !== null
    if (session) {
      requesting.value = session.requesting
      busyPlaylist.value = session.busyPlaylist ?? ''
      choice.value = initialChoice(session.lidarrOptions)
      savedOptions.value = session.lidarrOptions
      summaryOptions.value = session.lidarrOptions
      if (session.lidarrOptions) {
        summary.value = await getConfirmSummary()
      }
    }
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loading.value = false
  }
  if (hasSession.value && options.value === null) {
    await fetchOptions()
  }
})

function resetTicks(): void {
  ticks.value = emptyTicks()
}

function toggleArtist(id: number, on: boolean): void {
  const next = new Set(ticks.value.artistIds)
  if (on) {
    next.add(id)
  } else {
    next.delete(id)
  }
  ticks.value = { artistIds: next, albumIds: ticks.value.albumIds }
}

function toggleAlbum(musicbrainzId: string, on: boolean): void {
  const next = new Set(ticks.value.albumIds)
  if (on) {
    next.add(musicbrainzId)
  } else {
    next.delete(musicbrainzId)
  }
  ticks.value = { artistIds: ticks.value.artistIds, albumIds: next }
}

async function fetchOptions(): Promise<void> {
  busy.value = true
  try {
    options.value = await getLidarrOptions()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

function loadOptions(): Promise<void> {
  error.value = ''
  return fetchOptions()
}

async function saveOptions(): Promise<void> {
  const chosen = selection.value
  if (!chosen) {
    return
  }
  busy.value = true
  error.value = ''
  try {
    await saveLidarrOptions(chosen)
    savedOptions.value = chosen
    summaryOptions.value = chosen
    summary.value = await getConfirmSummary()
    resetTicks()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

async function refreshSummary(): Promise<void> {
  busy.value = true
  error.value = ''
  try {
    const session = await getSession()
    requesting.value = session?.requesting ?? false
    busyPlaylist.value = session?.busyPlaylist ?? ''
    savedOptions.value = session?.lidarrOptions
    summaryOptions.value = session?.lidarrOptions
    summary.value = session?.lidarrOptions ? await getConfirmSummary() : null
    resetTicks()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

async function skipGroups(albums: PlannedAlbum[]): Promise<void> {
  busy.value = true
  error.value = ''
  let failure = ''
  try {
    for (const id of groupsToSkip(albums)) {
      await skipAlbum(id, true)
    }
  } catch (e) {
    failure = errorMessage(e)
  }
  try {
    summary.value = await getConfirmSummary()
    resetTicks()
  } catch (e) {
    summary.value = null
    failure = failure || errorMessage(e)
  } finally {
    error.value = failure
    busy.value = false
  }
}

async function sendConfirm(): Promise<void> {
  const current = summary.value
  if (!current || !canSend.value) {
    return
  }
  busy.value = true
  error.value = ''
  try {
    await confirmRequests(current.planId, buildApprovals(current, ticks.value))
    await router.push('/progress')
  } catch (e) {
    const fresh = conflictSummary(e)
    if (fresh) {
      summary.value = fresh
      resetTicks()
    }
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

function goReview(): void {
  void router.push('/review')
}
</script>
