<template>
  <div class="app">
    <header>
      <h1>Playlist Bridge</h1>
      <nav aria-label="Main">
        <router-link to="/">Setup</router-link>
        <router-link to="/playlists">Playlists</router-link>
        <router-link to="/review">Review</router-link>
        <router-link to="/confirm">Confirm</router-link>
        <router-link to="/progress">Progress</router-link>
        <router-link to="/sync">Sync</router-link>
      </nav>
    </header>
    <div v-if="demoBanner" class="demo-banner" role="status">
      {{ demoBanner }}
      <button v-if="appStatus?.canLeaveDemo" type="button" class="secondary" :disabled="leaving" @click="goReal">Leave Demo Mode</button>
      <span v-if="leaveError" role="alert">{{ leaveError }}</span>
    </div>
    <p v-if="appStatus?.playlistName" class="muted" style="margin-bottom: 0.5rem">Open playlist: <strong>{{ appStatus.playlistName }}</strong></p>
    <main>
      <router-view :key="viewKey" />
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { leaveDemo } from './api/client'
import { errorMessage } from './logic/errors'
import { appStatus, refreshStatus } from './state/status'
import { DEMO_BANNER } from './logic/setup'

const router = useRouter()
const viewKey = ref(0)
const leaving = ref(false)
const leaveError = ref('')

async function goReal(): Promise<void> {
  leaving.value = true
  leaveError.value = ''
  try {
    await leaveDemo()
    await refreshStatus()
    await router.push('/playlists')
    viewKey.value++
  } catch (e) {
    leaveError.value = errorMessage(e)
  } finally {
    leaving.value = false
  }
}

const demoBanner = computed(() => (appStatus.value?.demo ? DEMO_BANNER : ''))

onMounted(() => {
  void refreshStatus()
})
</script>

<style>
* { box-sizing: border-box; margin: 0; padding: 0; }
body { font-family: system-ui, -apple-system, sans-serif; background: #0f0f0f; color: #e0e0e0; }
.app { max-width: 900px; margin: 0 auto; padding: 1rem; }
header { margin-bottom: 1rem; }
header h1 { font-size: 1.5rem; margin-bottom: 0.5rem; color: #1db954; }
nav { display: flex; flex-wrap: wrap; gap: 0.5rem 1rem; }
nav a { color: #888; text-decoration: none; padding: 0.25rem 0.5rem; border-radius: 4px; }
nav a.router-link-active { color: #1db954; background: #1a1a1a; }
nav a:focus-visible, button:focus-visible, input:focus-visible, select:focus-visible, a:focus-visible { outline: 2px solid #1db954; outline-offset: 2px; }
.demo-banner { background: #f39c12; color: #000; font-weight: 600; padding: 0.5rem 1rem; border-radius: 4px; margin-bottom: 1rem; }
main { background: #1a1a1a; border-radius: 8px; padding: 1.5rem; }
h2 { margin-bottom: 0.5rem; }
h3 { margin: 1rem 0 0.5rem; }
h4 { margin: 1rem 0 0.5rem; }
button { background: #1db954; color: #000; border: none; padding: 0.5rem 1rem; border-radius: 4px; cursor: pointer; font-weight: 600; margin: 0.25rem 0.25rem 0.25rem 0; }
button:hover { background: #1ed760; }
button:disabled { background: #333; color: #666; cursor: not-allowed; }
button.secondary { background: #333; color: #e0e0e0; }
button.secondary:hover { background: #444; }
button.danger { background: #e74c3c; color: #fff; }
button.danger:hover { background: #c0392b; }
button[aria-pressed="true"] { box-shadow: inset 0 0 0 2px #000, 0 0 0 2px #1db954; }
input, select { background: #2a2a2a; color: #e0e0e0; border: 1px solid #444; padding: 0.5rem; border-radius: 4px; width: 100%; max-width: 100%; }
input:focus, select:focus { outline: none; border-color: #1db954; }
input[type="checkbox"], input[type="radio"] { width: auto; margin-right: 0.5rem; }
label { display: block; margin-bottom: 0.25rem; color: #aaa; font-size: 0.875rem; }
.checkbox-row { display: flex; align-items: flex-start; gap: 0.5rem; margin: 0.5rem 0; color: #e0e0e0; }
.checkbox-row input { margin-top: 0.25rem; flex-shrink: 0; }
.field { margin-bottom: 1rem; }
.error { color: #e74c3c; margin: 0.5rem 0; }
.success { color: #1db954; margin: 0.5rem 0; }
.muted { color: #888; }
.text-link { color: #1db954; }
.warning { color: #f39c12; margin: 0.5rem 0; }
.panel { border: 1px solid #333; border-radius: 8px; padding: 1rem; margin-bottom: 1rem; }
.panel-title { color: #1db954; margin-bottom: 0.5rem; }
.highlighted td { background: #16321f; }
.panel.unresolved { border: 2px solid #f39c12; }
button.large { padding: 0.75rem 1.25rem; font-size: 1.05rem; }
code { overflow-wrap: anywhere; }
fieldset { min-width: 0; }
.badge { display: inline-block; padding: 0.125rem 0.5rem; border-radius: 10px; font-size: 0.75rem; font-weight: 600; }
.badge-exact { background: #1db954; color: #000; }
.badge-high { background: #2ecc71; color: #000; }
.badge-low { background: #f39c12; color: #000; }
.badge-none { background: #e74c3c; color: #fff; }
.badge-neutral { background: #666; color: #fff; }
.table-wrap { width: 100%; overflow-x: auto; }
table { width: 100%; border-collapse: collapse; }
th, td { text-align: left; padding: 0.5rem; border-bottom: 1px solid #333; vertical-align: top; }
th { color: #888; font-weight: 600; font-size: 0.875rem; }
ul.plain { list-style: disc; padding-left: 1.5rem; }
ul.plain li { margin: 0.25rem 0; }
@media (max-width: 480px) {
  .app { padding: 0.5rem; }
  main { padding: 1rem; }
}
</style>
