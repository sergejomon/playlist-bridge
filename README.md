# Playlist Bridge

Copies a Spotify playlist into Navidrome, for several users. It matches the songs against the Navidrome library, lets you choose releases on MusicBrainz for the missing ones, requests those albums in Lidarr, and then creates or updates the playlist in Navidrome.

The backend is a Quarkus application in `backend/`, the screens are a Vue application in `client/`. Both are served by one process.

## Using it

1. On the Setup page, connect your Spotify account. No Spotify app, client ID or key is needed. Spotify login goes through Lidarr's relay at `spotify.lidarr.audio`.
2. Pick a playlist on the Playlists page.
3. On the Review page, decide the doubtful matches, and select a release for every missing album or skip it. You can search by song, by album, by artist, or with a MusicBrainz ID or musicbrainz.org link, and open the chosen release in Lidarr.
4. The Confirm page shows what will be requested. Nothing is sent to Lidarr until you confirm.
5. The Progress page follows the requests.
6. Once the albums are downloaded and scanned by Navidrome, sync the playlist on the Sync page. A preview shows what will change.

Demo mode on the Setup page uses built-in fake data and writes to no real service. It is for local development only: it appears only when `BRIDGE_DEV_USER` is set, which the application accepts only when it listens on loopback.

Other applications, such as Cadence, can use your account with a token made on the API tokens page. A token is shown once, only its hash is stored, and it can be revoked there.

## Sign-in

The application has no login of its own. It reads `x-authentik-uid` and `x-authentik-username`, and only from the addresses in `BRIDGE_TRUSTED_PROXIES`. Each user sees only their own playlists.

## Settings

Everything is set with environment variables. `backend/.env.example` lists them.

| Variable | Use |
|---|---|
| `BRIDGE_PUBLIC_URL` | Address of the web application |
| `BRIDGE_API_URL` | Optional second address, for token requests to `/api` only |
| `BRIDGE_TRUSTED_PROXIES` | Networks allowed to send the identity headers |
| `BRIDGE_DEV_USER` | Local user without a proxy, only when the server listens on loopback |
| `LIDARR_URL`, `LIDARR_API_KEY` | Lidarr API |
| `LIDARR_PUBLIC_URL` | Lidarr address used in links |
| `LIDARR_ROOT_FOLDER`, `LIDARR_QUALITY_PROFILE`, `LIDARR_METADATA_PROFILE` | Names used for new artists, the same for everyone |
| `NAVIDROME_URL` | Navidrome API |
| `NAVIDROME_USER_HEADER` | Header that names the user to Navidrome, `x-authentik-username` by default |
| `MUSICBRAINZ_CONTACT` | Email or URL sent to MusicBrainz |
| `QUARKUS_DATASOURCE_JDBC_URL`, `QUARKUS_DATASOURCE_USERNAME`, `QUARKUS_DATASOURCE_PASSWORD` | PostgreSQL |

Navidrome must accept the user header from this application and from nobody who could forge it.

## Development

Needs Java 25, Node.js and Docker. Install the client packages once with `npm install`.

Set these in the terminal that runs the backend. A `backend/.env` file would also be read by the tests and change their results.

```sh
export BRIDGE_PUBLIC_URL=http://localhost:5173
export BRIDGE_DEV_USER=dev
export LIDARR_URL=http://127.0.0.1:8686
export LIDARR_API_KEY=unused-in-demo-mode
export LIDARR_PUBLIC_URL=http://127.0.0.1:8686
export LIDARR_ROOT_FOLDER=/music
export LIDARR_QUALITY_PROFILE=Lossless
export LIDARR_METADATA_PROFILE=Standard
export NAVIDROME_URL=http://127.0.0.1:4533
export MUSICBRAINZ_CONTACT=you@example.org
```

These values are enough for demo mode. For real use, point them at your services.

Run the backend and the client in two terminals:

```sh
cd backend && ./mvnw quarkus:dev
```

```sh
npm run dev
```

Open `http://localhost:5173`. Vite serves the screens and passes `/api` to Quarkus on port 8080. The port is fixed because the backend accepts no other development origin.

Quarkus Dev Services starts a PostgreSQL container for development and tests.

## Tests

```sh
cd backend && ./mvnw verify
```

```sh
npx vitest run tests/client-*.test.ts
npm run typecheck
```

`deploy/e2e/run.sh` tests the container against a real Navidrome, Lidarr and PostgreSQL. See `deploy/e2e/README.md`.

## Deployment

`docker build -t playlist-bridge .` builds one container. It keeps no files, all saved data is in PostgreSQL. Run one copy: Spotify tokens and running requests are in memory, so after a restart users connect Spotify again.

### Releases

In GitHub, open Actions, choose Release and run it on `main`. It runs the tests, takes the next version from the commit messages since the last release, and publishes `docker.hoohoot.org/serge/playlist-bridge` with the tag `<version>`. It then adds the version commit, the tag `v<version>` and a GitHub release. With no `feat`, `fix` or breaking change since the last release, it publishes nothing and fails.

If a run fails before the commit and tag are pushed, start a new run. Do not use "Re-run" once `main` has moved. If only the GitHub release is missing, create it by hand, with the version in place of `0.1.0`:

```sh
git fetch --tags origin
cog changelog --at v0.1.0 > notes.md
gh release create v0.1.0 --title v0.1.0 --notes-file notes.md
```

The repository needs the secrets `HARBOR_USERNAME` and `HARBOR_TOKEN`, from a robot account that can push and pull in the Harbor project `serge`.

## Known limits

- Albums appear in Navidrome only after it has scanned them.
- Syncing replaces the songs of the Navidrome playlist. The application never deletes a playlist.
- Only one playlist per user can request albums or sync at a time.
- Large playlists take a while to import and match. MusicBrainz allows one search per second for all users together.
