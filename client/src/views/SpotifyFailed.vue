<template>
  <div>
    <h2>Spotify</h2>
    <p class="error" role="alert">{{ SPOTIFY_FAILED_MESSAGE }}</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <button type="button" @click="connectSpotify" :disabled="busy">Connect Spotify</button>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { errorMessage } from '../logic/errors'
import { SPOTIFY_FAILED_MESSAGE, startSpotifyLogin } from '../logic/spotify'

const busy = ref(false)
const error = ref('')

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
