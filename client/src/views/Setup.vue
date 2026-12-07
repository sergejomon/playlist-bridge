<template>
  <div>
    <h2>Setup</h2>
    <p class="muted" style="margin-bottom: 1rem">Connect your Spotify account{{ appStatus?.demoAvailable ? ' or use demo mode' : '' }}.</p>

    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <div class="panel">
      <h3 class="panel-title">Current state</h3>
      <ul class="plain" v-if="appStatus">
        <li>Signed in as: <strong>{{ appStatus.username }}</strong></li>
        <li>Services: {{ appStatus.connected ? (appStatus.demo ? 'demo mode' : 'connected') : 'not connected' }}</li>
        <li>Spotify: {{ appStatus.spotifyConnected ? 'connected' : 'not connected' }}</li>
      </ul>
      <p v-else class="muted">The state could not be read.</p>

      <div v-if="showLogin">
        <p class="muted">Spotify is not connected yet.</p>
        <button type="button" @click="connectSpotify" :disabled="busy">Connect Spotify</button>
      </div>
    </div>

    <div class="panel">
      <h3 class="panel-title">Other apps</h3>
      <p class="muted">Let another app, such as Cadence, use your account with a token.</p>
      <router-link to="/tokens" class="text-link">API tokens</router-link>
    </div>

    <div v-if="appStatus?.demoAvailable" style="margin-bottom: 1.5rem">
      <button type="button" class="secondary" @click="startDemo" :disabled="busy">Demo Mode</button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { connect } from '../api/client'
import { errorMessage } from '../logic/errors'
import { DEMO_CONFIRM, showSpotifyLogin } from '../logic/setup'
import { startSpotifyLogin } from '../logic/spotify'
import { appStatus, refreshStatus } from '../state/status'

const router = useRouter()
const busy = ref(false)
const error = ref('')

const showLogin = computed(() => (appStatus.value ? showSpotifyLogin(appStatus.value) : false))

onMounted(() => {
  void refreshStatus()
})

async function startDemo(): Promise<void> {
  if (appStatus.value?.demo !== true && !window.confirm(DEMO_CONFIRM)) {
    return
  }
  busy.value = true
  error.value = ''
  try {
    await connect({ demo: true })
    await refreshStatus()
    await router.push('/playlists')
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

async function connectSpotify(): Promise<void> {
  busy.value = true
  error.value = ''
  try {
    await startSpotifyLogin((url) => window.location.assign(url))
  } catch (e) {
    error.value = errorMessage(e)
    busy.value = false
  }
}
</script>
