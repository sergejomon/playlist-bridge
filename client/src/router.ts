import { createRouter, createWebHistory } from 'vue-router'
import Setup from './views/Setup.vue'
import Playlists from './views/Playlists.vue'
import Review from './views/Review.vue'
import Confirm from './views/Confirm.vue'
import Progress from './views/Progress.vue'
import Sync from './views/Sync.vue'
import Tokens from './views/Tokens.vue'
import SpotifyConnected from './views/SpotifyConnected.vue'
import SpotifyFailed from './views/SpotifyFailed.vue'
import { refreshStatus } from './state/status'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', component: Setup },
    { path: '/playlists', component: Playlists },
    { path: '/review', component: Review },
    { path: '/confirm', component: Confirm },
    { path: '/progress', component: Progress },
    { path: '/sync', component: Sync },
    { path: '/tokens', component: Tokens },
    { path: '/spotify-connected', component: SpotifyConnected },
    { path: '/spotify-failed', component: SpotifyFailed },
  ],
})

router.afterEach(() => {
  void refreshStatus()
})

export default router
