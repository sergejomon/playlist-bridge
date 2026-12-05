<template>
  <div>
    <h2>Review Matches</h2>

    <p v-if="loading" class="muted">Loading session...</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <div v-if="!loading && !session">
      <p class="muted">No playlist is imported yet.</p>
      <router-link to="/playlists">Go to Playlists</router-link>
    </div>

    <div v-if="session">
      <h3>{{ session.playlistName }}</h3>
      <p v-if="skippedText" class="muted">{{ skippedText }}</p>

      <section class="panel" aria-labelledby="matched-heading">
        <h4 id="matched-heading">Matched songs ({{ matched.length }})</h4>
        <p v-if="matched.length === 0" class="muted">No matched songs yet.</p>
        <div class="table-wrap" v-else>
          <table>
            <thead>
              <tr>
                <th scope="col">#</th>
                <th scope="col">Spotify</th>
                <th scope="col">Navidrome</th>
                <th scope="col">Match</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="m in matched" :key="m.position">
                <td>{{ m.position + 1 }}</td>
                <td>{{ matchTitle(m) }}</td>
                <td>{{ navidromeTitle(m) }}</td>
                <td><span :class="'badge badge-' + m.confidence">{{ confidenceLabel(m.confidence) }}</span></td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <section v-if="doubtful.length > 0" class="panel" aria-labelledby="doubtful-heading">
        <h4 id="doubtful-heading" class="warning">Doubtful songs: check both sides</h4>
        <div v-for="m in doubtful" :key="m.position" class="panel" :aria-labelledby="'doubtful-' + m.position">
          <p :id="'doubtful-' + m.position">
            <strong>Track {{ m.position + 1 }}</strong>
          </p>
          <p>Spotify: {{ matchTitle(m) }} ({{ formatDuration(m.spotifyTrack.durationMs) }}, {{ m.spotifyTrack.album }})</p>
          <p>
            Navidrome:
            {{ m.navidromeMatch ? `${m.navidromeMatch.title} - ${m.navidromeMatch.artist} (${formatDuration(m.navidromeMatch.duration * 1000)}, ${m.navidromeMatch.album})` : 'no song' }}
          </p>
          <p class="muted">Decision: {{ decisionLabel(decisionOf(m)) }}</p>
          <button
            type="button"
            :aria-pressed="decisionOf(m) === 'accepted'"
            :disabled="busy"
            @click="decide(m, true)"
          >Accept</button>
          <button
            type="button"
            class="secondary"
            :aria-pressed="decisionOf(m) === 'rejected'"
            :disabled="busy"
            @click="decide(m, false)"
          >Reject</button>
        </div>
      </section>

      <section class="panel" aria-labelledby="missing-heading">
        <h4 id="missing-heading">Missing albums ({{ session.albumGroups.length }})</h4>
        <p v-if="session.albumGroups.length === 0" class="muted">No missing albums.</p>

        <div style="margin-bottom: 0.5rem">
          <button type="button" class="secondary" :disabled="busy || checking" @click="checkNavidrome">{{ checkingNavidrome ? 'Checking Navidrome...' : 'Check Navidrome' }}</button>
          <button type="button" class="secondary" :disabled="busy || checking" @click="checkAlbums">{{ checkingLidarr ? 'Checking Lidarr...' : 'Check Lidarr' }}</button>
        </div>
        <p v-if="checkText" role="status" class="muted">{{ checkText }}</p>

        <div v-if="searchable.length > 0 || searching" style="margin-bottom: 0.5rem">
          <button v-if="!searching" type="button" class="large" :disabled="busy" @click="searchAll">Search all ({{ searchable.length }} album{{ searchable.length === 1 ? '' : 's' }})</button>
          <button v-else type="button" class="secondary large" :disabled="stopRequested" @click="stopRequested = true">{{ stopRequested ? 'Stopping...' : 'Stop' }}</button>
        </div>
        <p v-if="progressText" role="status">{{ progressText }}</p>
        <ul v-if="failedSearches.length > 0" class="plain error">
          <li v-for="f in failedSearches" :key="f">{{ f }}</li>
        </ul>

        <div v-for="group in session.albumGroups" :key="group.spotifyAlbumId" :id="'group-' + group.spotifyAlbumId" tabindex="-1" :class="['panel', { unresolved: isUnresolved(group) }]">
          <div>
            <strong>{{ groupLabel(group) }}</strong>
            <span class="muted"> ({{ group.tracks.length }} song{{ group.tracks.length === 1 ? '' : 's' }})</span>
            <span class="badge badge-neutral" style="margin-left: 0.5rem">{{ stateText(group) }}</span>
            <p v-if="checkFor(group, checks)" :class="checkFor(group, checks)?.state === 'downloaded' ? 'success' : 'warning'">Lidarr: {{ checkLabel(checkFor(group, checks)!) }}</p>
          </div>

          <p v-if="isUnresolved(group)" class="warning"><strong>Not resolved:</strong> choose a release or skip it.</p>
          <ul class="plain">
            <li v-for="t in group.tracks" :key="t.position">
              {{ t.spotifyTrack.name }} <span class="muted">- {{ t.spotifyTrack.artists.join(', ') }} ({{ formatDuration(t.spotifyTrack.durationMs) }})</span>
              <span v-if="t.closest" class="muted" style="display: block">Closest in Navidrome, not the same enough: {{ t.closest.title }} - {{ t.closest.artist }} ({{ formatDuration(t.closest.duration * 1000) }}, {{ t.closest.album }})</span>
            </li>
          </ul>
          <p v-if="searchOutcome(group)" class="warning">{{ searchOutcome(group) }}</p>

          <div v-if="groupState(group) !== 'skipped'" style="margin-top: 0.5rem">
            <span v-if="busyGroup === group.spotifyAlbumId" role="status">Searching...</span>
            <template v-if="group.tracks.length > 1">
              <label :for="'song-' + group.spotifyAlbumId">Song to search</label>
              <select :id="'song-' + group.spotifyAlbumId" v-model="songChoice[group.spotifyAlbumId]" :disabled="busy">
                <option :value="undefined">All songs</option>
                <option v-for="t in group.tracks" :key="t.position" :value="t.spotifyTrack.id">{{ t.spotifyTrack.name }}</option>
              </select>
            </template>
            <button type="button" class="secondary" :disabled="busy" @click="search(group, { mode: 'song', trackId: songChoice[group.spotifyAlbumId] })">Search by song</button>
            <button type="button" class="secondary" :disabled="busy" @click="search(group, { mode: 'album' })">Search by album</button>
            <button type="button" class="secondary" :disabled="busy" @click="search(group, { mode: 'artist' })">Search by artist</button>
            <button type="button" class="secondary" :disabled="busy || group.selectedCandidateId === undefined" :title="group.selectedCandidateId === undefined ? 'Choose a release first.' : undefined" @click="openLidarr(group)">Open in Lidarr</button>
            <button type="button" class="secondary" :disabled="busy" :aria-expanded="edits[group.spotifyAlbumId] !== undefined" @click="toggleEdit(group)">Edit search</button>
            <p v-if="blockedPage(group)"><a :href="blockedPage(group)" target="_blank" rel="noopener noreferrer">Open the Lidarr page</a></p>
            <div class="field">
              <label :for="'reference-' + group.spotifyAlbumId">MusicBrainz release ID or link</label>
              <input :id="'reference-' + group.spotifyAlbumId" v-model="references[group.spotifyAlbumId]" maxlength="300" />
              <button type="button" class="secondary" :disabled="busy || !canSearchReference(references[group.spotifyAlbumId])" @click="search(group, referenceSearch(references[group.spotifyAlbumId] ?? ''))">Search by MusicBrainz ID</button>
            </div>
            <div v-if="edits[group.spotifyAlbumId]" class="panel">
              <div v-if="group.tracks.length > 1" class="field">
                <label :for="'edit-track-' + group.spotifyAlbumId">Song from your playlist</label>
                <select :id="'edit-track-' + group.spotifyAlbumId" v-model="edits[group.spotifyAlbumId].trackId" :disabled="busy" @change="refillEdit(group)">
                  <option v-for="t in group.tracks" :key="t.position" :value="t.spotifyTrack.id">{{ t.spotifyTrack.name }}</option>
                </select>
              </div>
              <div class="field"><label :for="'edit-artist-' + group.spotifyAlbumId">Artist (may be empty)</label><input :id="'edit-artist-' + group.spotifyAlbumId" v-model="edits[group.spotifyAlbumId].artist" maxlength="300" /></div>
              <div class="field"><label :for="'edit-title-' + group.spotifyAlbumId">Song</label><input :id="'edit-title-' + group.spotifyAlbumId" v-model="edits[group.spotifyAlbumId].title" maxlength="300" /></div>
              <div class="field"><label :for="'edit-album-' + group.spotifyAlbumId">Album</label><input :id="'edit-album-' + group.spotifyAlbumId" v-model="edits[group.spotifyAlbumId].album" maxlength="300" /></div>
              <button type="button" :disabled="busy || !canSearchForm('song', edits[group.spotifyAlbumId])" @click="search(group, editedSearch('song', edits[group.spotifyAlbumId]))">Search this song</button>
              <button type="button" :disabled="busy || !canSearchForm('album', edits[group.spotifyAlbumId])" @click="search(group, editedSearch('album', edits[group.spotifyAlbumId]))">Search this album</button>
            </div>
            <button
              v-if="group.selectedCandidateId !== undefined"
              type="button"
              class="secondary"
              :disabled="busy"
              @click="choose(group, null)"
            >Clear choice</button>
          </div>

          <fieldset v-if="group.candidates.length > 0 && groupState(group) !== 'skipped'" style="margin-top: 0.5rem; border: none">
            <legend class="muted">{{ canCollapse(group) && !expanded.has(group.spotifyAlbumId) ? 'Chosen release' : 'Releases found' }}</legend>
            <template v-for="c in visibleCandidates(group, expanded.has(group.spotifyAlbumId))" :key="c.musicbrainzId">
            <div class="checkbox-row">
              <input
                :id="'release-' + group.spotifyAlbumId + '-' + c.musicbrainzId"
                type="radio"
                :name="'release-' + group.spotifyAlbumId"
                :value="c.musicbrainzId"
                :checked="group.selectedCandidateId === c.musicbrainzId"
                :disabled="busy"
                @change="choose(group, c.musicbrainzId)"
              />
              <label :for="'release-' + group.spotifyAlbumId + '-' + c.musicbrainzId" style="color: #e0e0e0; margin: 0">
                {{ c.name }} - {{ c.artist }}, {{ candidateYearLabel(c) }}, {{ candidateTypeLabel(c) }},
                {{ candidateCoverage(group, c) }}
                <span v-if="!isRequestable(c)" class="warning" style="display: block">Various Artists compilation: the app cannot request it.</span>
                <span v-if="isSharedCredit(c)" class="muted" style="display: block">Several artists: Confirm asks Lidarr which artist it files this under.</span>
                <span v-if="coverageOf(group, c).probable.length > 0" style="display: block">Probably found: {{ songNames(coverageOf(group, c).probable) }}</span>
                <template v-if="coverageOf(group, c).notFound.length > 0">
                  <span v-if="coverageOf(group, c).found.length > 0" class="success" style="display: block">Found: {{ songNames(coverageOf(group, c).found) }}</span>
                  <span class="warning" style="display: block">Not confirmed yet (use Show songs to check): {{ songNames(coverageOf(group, c).notFound) }}</span>
                </template>
              </label>
            </div>
            <div style="margin-left: 1.5rem">
              <button type="button" class="secondary" :disabled="busy" :aria-expanded="isOpen(group, c.musicbrainzId)" :aria-label="(isOpen(group, c.musicbrainzId) ? 'Hide songs of ' : 'Show songs of ') + c.name" @click="toggleSongs(group, c.musicbrainzId)">{{ isOpen(group, c.musicbrainzId) ? 'Hide songs' : 'Show songs' }}</button>
              <TrackListPanel v-if="isOpen(group, c.musicbrainzId)" :group-id="group.spotifyAlbumId" :musicbrainz-id="c.musicbrainzId" :disabled="busy" @loaded="applyTrackList(group.spotifyAlbumId, $event)" />
            </div>
            </template>
            <button v-if="canCollapse(group)" type="button" class="secondary" :aria-expanded="expanded.has(group.spotifyAlbumId)" @click="setExpanded(group.spotifyAlbumId, !expanded.has(group.spotifyAlbumId))">{{ otherReleasesLabel(group, expanded.has(group.spotifyAlbumId)) }}</button>
          </fieldset>

          <div style="margin-top: 0.5rem">
            <button type="button" class="secondary" :disabled="busy" @click="toggleSkip(group)">
              {{ groupState(group) === 'skipped' ? 'Undo skip' : 'Skip' }}
            </button>
          </div>
        </div>
      </section>

      <div class="panel">
        <p v-if="offerSync" class="success">Nothing needs an album choice. You can go straight to Sync.</p>
        <button type="button" :disabled="busy" @click="goConfirm">Continue to Confirm</button>
        <button v-if="offerSync" type="button" class="secondary" :disabled="busy" @click="goSync">Go to Sync</button>
        <div v-if="showUnresolved && unresolved.length > 0">
          <p class="warning" role="alert">{{ unresolved.length }} album{{ unresolved.length === 1 ? ' is' : 's are' }} not resolved.</p>
          <button type="button" :disabled="busy" @click="skipUnresolved">{{ skipUnresolvedLabel(unresolved.length) }}</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, nextTick, onBeforeUnmount, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError, checkLidarr, decideMatch, getLidarrPage, rematch, getSession, searchAlbums, selectAlbum, skipAlbum } from '../api/client'
import { errorMessage } from '../logic/errors'
import { openInNewTab } from '../logic/lidarr'
import { candidateCoverage, canCollapse, canContinueReview, canSearchForm, canSearchReference, referenceSearch, checkFor, checkLabel, editedSearch, rematchText, coverageOf, decisionLabel, decisionOf, groupLabel, groupState, isDoubtful, isMatched, isRequestable, isSharedCredit, openGroups, offerSyncDirectly, otherReleasesLabel, runInSequence, searchForm, searchOutcome, searchTargets, skippedNotice, skipUnresolvedLabel, songNames, visibleCandidates } from '../logic/review'
import { candidateTypeLabel, candidateYearLabel, confidenceLabel, formatDuration, matchTitle, navidromeTitle } from '../logic/labels'
import TrackListPanel from './TrackListPanel.vue'
import type { SearchForm } from '../logic/review'
import type { AlbumGroup, LidarrCheck, SearchRequest, SessionView, TrackList, TrackMatch } from '../types'

const router = useRouter()
const loading = ref(true)
const busy = ref(false)
const busyGroup = ref('')
const error = ref('')
const session = ref<SessionView | null>(null)
const searching = ref(false)
const checks = ref<LidarrCheck[]>([])
const checkingNavidrome = ref(false)
const checkingLidarr = ref(false)
const checkText = ref('')
const checking = computed(() => checkingNavidrome.value || checkingLidarr.value)
const stopRequested = ref(false)
const showUnresolved = ref(false)
const progressText = ref('')
const failedSearches = ref<string[]>([])
const edits = ref<Record<string, SearchForm>>({})
const songChoice = ref<Record<string, string | undefined>>({})
const references = ref<Record<string, string | undefined>>({})
const lidarrLinks = ref<Record<string, { release: string; url: string } | undefined>>({})
const expanded = ref<ReadonlySet<string>>(new Set())
const openLists = ref<ReadonlySet<string>>(new Set())

const matched = computed<TrackMatch[]>(() => (session.value?.matches ?? []).filter(isMatched))
const doubtful = computed<TrackMatch[]>(() => (session.value?.matches ?? []).filter(isDoubtful))
const groups = computed<AlbumGroup[]>(() => session.value?.albumGroups ?? [])
const searchable = computed<string[]>(() => searchTargets(groups.value))
const unresolved = computed(() => openGroups(groups.value))
const canContinue = computed(() => canContinueReview(groups.value))
const offerSync = computed(() => offerSyncDirectly(groups.value))
const skippedText = computed(() => skippedNotice(session.value?.skippedCount ?? 0))

onMounted(async () => {
  try {
    session.value = await getSession()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loading.value = false
  }
  if (session.value?.awaitingNavidrome && !session.value.requesting && !session.value.syncing) {
    await checkNavidrome()
  }
})

let left = false

onBeforeUnmount(() => {
  left = true
  stopRequested.value = true
})

async function checkNavidrome(): Promise<void> {
  checkingNavidrome.value = true
  checkText.value = 'Checking Navidrome for new songs...'
  try {
    const { added } = await rematch()
    if (!left) {
      session.value = await getSession()
      checkText.value = rematchText(added)
    }
  } catch (e) {
    checkText.value = ''
    error.value = errorMessage(e)
  } finally {
    checkingNavidrome.value = false
  }
}

async function checkAlbums(): Promise<void> {
  checkingLidarr.value = true
  checkText.value = 'Checking Lidarr. It only reads, it requests nothing.'
  try {
    checks.value = await checkLidarr()
    checkText.value = checks.value.length === 0
      ? 'No missing album has a chosen release to check.'
      : `${checks.value.length} albums checked in Lidarr.`
  } catch (e) {
    checkText.value = ''
    error.value = errorMessage(e)
  } finally {
    checkingLidarr.value = false
  }
}

function isUnresolved(group: AlbumGroup): boolean {
  return showUnresolved.value && groupState(group) === 'open'
}

function groupName(id: string): string {
  const group = groups.value.find((g) => g.spotifyAlbumId === id)
  return group ? groupLabel(group) : 'an album'
}

async function searchOne(id: string, request?: SearchRequest): Promise<void> {
  replaceGroup(await searchAlbums(id, request))
}

function toggleEdit(group: AlbumGroup): void {
  const id = group.spotifyAlbumId
  if (edits.value[id]) {
    delete edits.value[id]
  } else {
    edits.value[id] = searchForm(group, songChoice.value[id])
  }
}

function refillEdit(group: AlbumGroup): void {
  const id = group.spotifyAlbumId
  edits.value[id] = { ...searchForm(group, edits.value[id].trackId), album: edits.value[id].album }
}

function setExpanded(id: string, on: boolean): void {
  const next = new Set(expanded.value)
  if (on) {
    next.add(id)
  } else {
    next.delete(id)
  }
  expanded.value = next
}

function listKey(group: AlbumGroup, musicbrainzId: string): string {
  return `${group.spotifyAlbumId}/${musicbrainzId}`
}

function isOpen(group: AlbumGroup, musicbrainzId: string): boolean {
  return openLists.value.has(listKey(group, musicbrainzId))
}

function toggleSongs(group: AlbumGroup, musicbrainzId: string): void {
  const next = new Set(openLists.value)
  const key = listKey(group, musicbrainzId)
  if (!next.delete(key)) {
    next.add(key)
  }
  openLists.value = next
}

function applyTrackList(groupId: string, list: TrackList): void {
  const group = groups.value.find((g) => g.spotifyAlbumId === groupId)
  if (!group) {
    return
  }
  const ids = (state: string) => list.songs.filter((x) => x.state === state).map((x) => x.trackId)
  replaceGroup({
    ...group,
    candidates: group.candidates.map((c) => {
      if (c.musicbrainzId !== list.musicbrainzId) {
        return c
      }
      const matchedTrackIds = [...new Set([...c.matchedTrackIds, ...ids('found')])]
      const probableTrackIds = [...new Set([...(c.probableTrackIds ?? []), ...ids('probable')])].filter((x) => !matchedTrackIds.includes(x))
      return { ...c, matchedTrackIds, probableTrackIds }
    }),
  })
}

function stateText(group: AlbumGroup): string {
  const state = groupState(group)
  if (state === 'skipped') {
    return 'Skipped'
  }
  return state === 'chosen' ? 'Release chosen' : 'Open'
}

function replaceGroup(updated: AlbumGroup): void {
  if (!session.value) {
    return
  }
  session.value = {
    ...session.value,
    albumGroups: session.value.albumGroups.map((g) => (g.spotifyAlbumId === updated.spotifyAlbumId ? updated : g)),
  }
}

async function decide(match: TrackMatch, accepted: boolean): Promise<void> {
  if (!session.value) {
    return
  }
  busy.value = true
  error.value = ''
  try {
    const result = await decideMatch(match.position, accepted)
    session.value = { ...session.value, matches: result.matches, albumGroups: result.albumGroups }
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

async function search(group: AlbumGroup, request: SearchRequest): Promise<void> {
  busy.value = true
  busyGroup.value = group.spotifyAlbumId
  error.value = ''
  try {
    await searchOne(group.spotifyAlbumId, request)
    setExpanded(group.spotifyAlbumId, true)
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
    busyGroup.value = ''
  }
}

function blockedPage(group: AlbumGroup): string | undefined {
  const link = lidarrLinks.value[group.spotifyAlbumId]
  return link && link.release === group.selectedCandidateId ? link.url : undefined
}

async function openLidarr(group: AlbumGroup): Promise<void> {
  const id = group.spotifyAlbumId
  const release = group.selectedCandidateId
  if (release === undefined) {
    return
  }
  busy.value = true
  error.value = ''
  delete lidarrLinks.value[id]
  try {
    const url = await openInNewTab(async () => (await getLidarrPage(id)).url, () => window.open('', '_blank'))
    if (url !== undefined) {
      lidarrLinks.value[id] = { release, url }
    }
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

async function searchAll(): Promise<void> {
  busy.value = true
  searching.value = true
  stopRequested.value = false
  error.value = ''
  failedSearches.value = []
  const targets = searchTargets(groups.value)
  const result = await runInSequence(targets, (id, index) => {
    progressText.value = `Searching ${index + 1} of ${targets.length}: ${groupName(id)}`
    return searchOne(id)
  }, {
    shouldStop: () => stopRequested.value,
    isFatal: (e) => e instanceof ApiError && (e.status === 409 || e.status === 400),
  })
  failedSearches.value = result.failures.map((f) => `${groupName(f.id)}: ${errorMessage(f.error)}`)
  progressText.value = `${result.stopped ? 'Search stopped' : 'Search finished'}: ${result.completed.length} of ${targets.length} albums searched.`
  searching.value = false
  busy.value = false
}

async function choose(group: AlbumGroup, musicbrainzId: string | null): Promise<void> {
  busy.value = true
  error.value = ''
  try {
    replaceGroup(await selectAlbum(group.spotifyAlbumId, musicbrainzId))
    setExpanded(group.spotifyAlbumId, false)
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

async function toggleSkip(group: AlbumGroup): Promise<void> {
  busy.value = true
  error.value = ''
  try {
    replaceGroup(await skipAlbum(group.spotifyAlbumId, groupState(group) !== 'skipped'))
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

async function goConfirm(): Promise<void> {
  if (canContinue.value) {
    await router.push('/confirm')
    return
  }
  showUnresolved.value = true
  await nextTick()
  const first = document.getElementById(`group-${unresolved.value[0].spotifyAlbumId}`)
  first?.scrollIntoView({ block: 'center' })
  first?.focus({ preventScroll: true })
}

async function skipUnresolved(): Promise<void> {
  busy.value = true
  error.value = ''
  const ids = unresolved.value.map((g) => g.spotifyAlbumId)
  try {
    for (const [index, id] of ids.entries()) {
      progressText.value = `Skipping ${index + 1} of ${ids.length}`
      replaceGroup(await skipAlbum(id, true))
    }
    await router.push(offerSync.value ? '/sync' : '/confirm')
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    progressText.value = ''
    busy.value = false
  }
}

function goSync(): void {
  void router.push('/sync')
}
</script>
