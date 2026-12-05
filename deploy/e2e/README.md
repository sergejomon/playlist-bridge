# Playlist Bridge end-to-end test

Runs the application built from `Dockerfile` against a real Navidrome 0.65, a real Lidarr, PostgreSQL 18 and PgBouncer in transaction mode in Docker.

## Run

```sh
deploy/e2e/run.sh
```

Needs Docker with Compose, `curl`, `jq`, `ffmpeg`, `openssl` and internet access (images, Maven Central, the npm registry, the Lidarr metadata service and MusicBrainz).

Each run starts from nothing, uses only the Compose project `playlist-bridge-e2e`, publishes random ports on `127.0.0.1`, and removes its containers, volumes and `deploy/e2e/.work` at the end. Run one copy at a time. The Lidarr API key and the passwords are generated for each run.

| Variable | Use |
|---|---|
| `E2E_KEEP=1` | Keep containers, volumes and `.work` for inspection. The next run removes them. |
| `E2E_SUBNET`, `E2E_GATEWAY` | Change the test network (default `172.31.232.0/24`, `172.31.232.1`) if it clashes with a network or VPN of the host. |

## What it checks

- The migrations run on PostgreSQL 18 through PgBouncer in transaction mode, with a read-only container file system.
- The web application answers with the public `Host`, as the health probes send it, and refuses any other.
- Requests without identity, identity headers from a peer outside `BRIDGE_TRUSTED_PROXIES` and identity headers on the API address are refused.
- A second user cannot read or change the first user's playlist.
- A token is created, only its hash is stored, it works at the API address from any peer, it is refused on browser-only routes and after it is revoked. The playlist flow runs with this token.
- Matching by ISRC and by title and artist, one doubtful match that is accepted, album groups.
- Release search on MusicBrainz, also by artist and by MusicBrainz ID or release link, song list, selection, skip, Lidarr options, confirmation.
- The Lidarr page address before and after Lidarr has the album.
- In Lidarr: the artist is added unmonitored, only the requested album is monitored, the album search is sent.
- After a restart of the application the session and the token remain, and resuming sends no second search.
- After the missing files are written and rescanned: Lidarr imports them, the application reports the album as completed, the Navidrome playlist is updated in source order, and a repeated sync changes nothing.
- A user with an accented name acts as exactly that Navidrome user.
- The application log holds no API key, database password or token.

## What it does not prove

- Spotify login, playlist listing and import: the imported playlists are written directly into the database.
- Indexers, download clients, the Lidarr queue and its failure states: the download is simulated by writing silent files with MusicBrainz tags.
- Matching of real audio files: tags are ideal, and the audio is silence.
- An existing or unmonitored artist, approvals, retry of a search, a restart in the middle of a request run, the "not found" state after a search.
- The authentik gateway, the Kubernetes manifests, the ExternalSecret and the network policies: identity headers are sent by the script from the network gateway.
- The cluster's own PgBouncer settings and TLS to the database.
- That Navidrome refuses the identity header from outside the test network.
- The behaviour of the web interface in a browser.

Results depend on live MusicBrainz and Lidarr metadata, so a change or an outage there can fail the test.
