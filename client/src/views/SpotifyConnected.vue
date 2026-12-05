<template>
  <div>
    <h2>Spotify</h2>
    <p class="success" role="status">{{ SPOTIFY_CONNECTED_MESSAGE }}</p>
  </div>
</template>

<script setup lang="ts">
import { SPOTIFY_CONNECTED_MESSAGE } from '../logic/spotify'
</script>
