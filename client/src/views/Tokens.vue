<template>
  <div>
    <h2>API tokens</h2>
    <p class="muted" style="margin-bottom: 1rem">A token lets another app, such as Cadence, use your account.</p>

    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <form class="panel" @submit.prevent="create" autocomplete="off">
      <div class="field">
        <label for="token-name">Name</label>
        <input id="token-name" v-model="name" :maxlength="TOKEN_NAME_LENGTH * 2" :placeholder="TOKEN_NAME_PLACEHOLDER" autocomplete="off" />
      </div>
      <button type="submit" :disabled="busy || !isTokenName(name)">Create token</button>
    </form>

    <div v-if="created" class="panel">
      <p class="warning">{{ TOKEN_SHOWN_ONCE }}</p>
      <p>Token: <code>{{ created.token }}</code></p>
      <p v-if="appStatus?.apiUrl">API address: <code>{{ appStatus.apiUrl }}</code></p>
      <p v-else class="muted">{{ NO_API_ADDRESS }}</p>
      <button type="button" @click="copy">Copy token</button>
      <p v-if="copied" class="success" role="status">Copied.</p>
      <p v-if="copyError" class="error" role="alert">{{ copyError }}</p>
    </div>

    <p v-if="loading" class="muted">Loading tokens...</p>
    <p v-else-if="loaded && tokens.length === 0" class="muted">No tokens yet.</p>

    <div class="table-wrap" v-if="tokens.length > 0">
      <table>
        <thead>
          <tr>
            <th scope="col">Name</th>
            <th scope="col">Created</th>
            <th scope="col">Last use</th>
            <th scope="col"><span class="muted">Action</span></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="token in tokens" :key="token.id">
            <td><strong>{{ token.name }}</strong></td>
            <td>{{ dateLabel(token.createdAt) }}</td>
            <td>{{ lastUseLabel(token.lastUsedAt) }}</td>
            <td>
              <button type="button" class="danger" :disabled="busy" :aria-label="'Revoke ' + token.name" @click="revoke(token)">Revoke</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { createToken, getTokens, revokeToken } from '../api/client'
import { errorMessage } from '../logic/errors'
import {
  COPY_FAILED,
  NO_API_ADDRESS,
  TOKEN_NAME_LENGTH,
  TOKEN_NAME_PLACEHOLDER,
  TOKEN_SHOWN_ONCE,
  copyText,
  dateLabel,
  isTokenName,
  lastUseLabel,
  revokeWarning,
} from '../logic/tokens'
import { appStatus, refreshStatus } from '../state/status'
import type { ApiToken, CreatedToken } from '../types'

const tokens = ref<ApiToken[]>([])
const created = ref<CreatedToken | null>(null)
const name = ref('')
const busy = ref(false)
const loading = ref(true)
const loaded = ref(false)
const error = ref('')
const copied = ref(false)
const copyError = ref('')

onMounted(async () => {
  void refreshStatus()
  await load()
  loading.value = false
})

async function load(): Promise<void> {
  try {
    tokens.value = await getTokens()
    loaded.value = true
  } catch (e) {
    error.value = errorMessage(e)
  }
}

async function create(): Promise<void> {
  if (busy.value || !isTokenName(name.value)) {
    return
  }
  busy.value = true
  error.value = ''
  copied.value = false
  copyError.value = ''
  try {
    created.value = await createToken(name.value.trim())
    name.value = ''
    await load()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}

async function copy(): Promise<void> {
  if (!created.value) {
    return
  }
  copied.value = await copyText(created.value.token, navigator.clipboard)
  copyError.value = copied.value ? '' : COPY_FAILED
}

async function revoke(token: ApiToken): Promise<void> {
  if (!window.confirm(revokeWarning(token.name))) {
    return
  }
  busy.value = true
  error.value = ''
  try {
    await revokeToken(token.id)
    if (created.value?.id === token.id) {
      created.value = null
    }
    await load()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}
</script>
