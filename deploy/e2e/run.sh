#!/usr/bin/env bash
set -euo pipefail

HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
WORK="$HERE/.work"

export E2E_WORK="$WORK"
export E2E_SUBNET="${E2E_SUBNET:-172.31.232.0/24}"
export E2E_GATEWAY="${E2E_GATEWAY:-172.31.232.1}"
export E2E_PUBLIC_HOST=playlist-bridge.e2e.test
export E2E_API_HOST=playlist-bridge-api.e2e.test
E2E_UID=$(id -u)
E2E_GID=$(id -g)
E2E_LIDARR_API_KEY=$(openssl rand -hex 16)
E2E_DB_PASSWORD=$(openssl rand -hex 16)
NAVIDROME_PASSWORD=$(openssl rand -hex 16)
export E2E_UID E2E_GID E2E_LIDARR_API_KEY E2E_DB_PASSWORD

ALICE=e2e-alice
BOB=e2e-bob
ADMIN=e2e-admin
ACCENT=$'e2e-jos\xc3\xa9'
PLAIN=e2e-jose
PLAYLIST_ID=e2eplaylist
PLAYLIST_NAME="E2E Bridge Mix"
ACCENT_PLAYLIST_ID=e2eaccent
ACCENT_PLAYLIST_NAME="E2E Accent Mix"
DUMMY_GROUP=e2e-album-dummy
SKIPPED_GROUP=e2e-album-ram
PORTISHEAD=8f6bd1e4-fbe1-4f50-aa9b-94c450ec0f11
TOKEN=

compose() {
    docker compose -p playlist-bridge-e2e --env-file /dev/null -f "$HERE/compose.yaml" "$@"
}

step() {
    printf '\n== %s\n' "$*"
}

pass() {
    printf 'ok   %s\n' "$*"
}

fail() {
    printf 'FAIL: %s\n' "$*" >&2
    exit 1
}

cleanup() {
    local status=$?
    trap - EXIT
    if [ "$status" -ne 0 ]; then
        printf '\n== Last service logs\n' >&2
        compose logs --no-color --tail 40 >&2 || true
    fi
    if [ "${E2E_KEEP:-0}" = 1 ]; then
        printf '\nContainers and volumes of project playlist-bridge-e2e are kept. The next run removes them.\n'
    else
        compose down --volumes --remove-orphans >/dev/null 2>&1 || printf 'WARNING: cleanup failed\n' >&2
        rm -rf "$WORK"
    fi
    if [ "$status" -eq 0 ]; then
        printf '\nPASS\n'
    else
        printf '\nFAILED\n' >&2
    fi
    exit "$status"
}

check() {
    local what=$1 json=$2 filter=$3
    shift 3
    if ! jq -e "$@" "$filter" >/dev/null <<<"$json"; then
        printf '%s\n' "$json" | head -c 4000 >&2
        printf '\n' >&2
        fail "$what"
    fi
    pass "$what"
}

http() {
    local expected=$1 answer status
    shift
    answer=$(curl -sS --max-time 600 -w '\n%{http_code}' "$@") || fail "no answer: ${*: -1}"
    status=${answer##*$'\n'}
    answer=${answer%$'\n'*}
    if [ "$status" != "$expected" ]; then
        printf '%s\n' "$answer" | head -c 4000 >&2
        printf '\n' >&2
        fail "expected $expected, got $status: ${*: -1}"
    fi
    printf '%s' "$answer"
}

browser() {
    local user=$1 expected=$2 method=$3 path=$4
    local args=(-X "$method" -H "Host: $E2E_PUBLIC_HOST" -H "x-authentik-uid: $(uid_of "$user")"
        -H "x-authentik-username: $user")
    if [ $# -ge 5 ]; then
        args+=(-H 'content-type: application/json' --data "$5")
    fi
    http "$expected" "${args[@]}" "$BRIDGE_URL/api$path"
}

app() {
    local expected=$1 method=$2 path=$3
    local args=(-X "$method" -H "Host: $E2E_API_HOST" -H "Authorization: Bearer $TOKEN"
        -H "X-Playlist-Id: $PLAYLIST_ID")
    if [ $# -ge 4 ]; then
        args+=(-H 'content-type: application/json' --data "$4")
    fi
    http "$expected" "${args[@]}" "$BRIDGE_URL/api$path"
}

outsider() {
    compose exec -T lidarr curl -s -o /dev/null -w '%{http_code}' "$@"
}

uid_of() {
    case $1 in
        "$ALICE") printf 'uid-e2e-alice' ;;
        "$BOB") printf 'uid-e2e-bob' ;;
        "$ACCENT") printf 'uid-e2e-accent' ;;
        *) fail "unknown user $1" ;;
    esac
}

lidarr() {
    local expected=$1 method=$2 path=$3
    local args=(-X "$method" -H "x-api-key: $E2E_LIDARR_API_KEY")
    if [ $# -ge 4 ]; then
        args+=(-H 'content-type: application/json' --data "$4")
    fi
    http "$expected" "${args[@]}" "$LIDARR_URL/api/v1$path"
}

subsonic() {
    local user=$1 method=$2 answer
    shift 2
    local args=(-G -H "x-authentik-username: $user" --data-urlencode "u=$user" -d v=1.16.1 -d c=e2e -d f=json)
    local pair
    for pair in "$@"; do
        args+=(--data-urlencode "$pair")
    done
    answer=$(http 200 "${args[@]}" "$NAVIDROME_URL/rest/$method")
    jq -e '."subsonic-response".status == "ok"' >/dev/null <<<"$answer" || fail "Navidrome $method: $answer"
    jq '."subsonic-response"' <<<"$answer"
}

database() {
    local name=$1
    shift
    compose exec -T -e PGPASSWORD="$E2E_DB_PASSWORD" postgres \
        psql -X -q -At -v ON_ERROR_STOP=1 -h pgbouncer -p 5432 -U playlistbridge -d "$name" "$@"
}

wait_until() {
    local what=$1 seconds=$2
    shift 2
    local deadline=$((SECONDS + seconds))
    until "$@" >/dev/null 2>&1; do
        if [ "$SECONDS" -ge "$deadline" ]; then
            fail "timed out after ${seconds}s waiting for $what"
        fi
        read -rt 2 <>"$WORK/pause" || true
    done
    pass "$what"
}

published() {
    local address
    address=$(compose port "$1" "$2")
    printf 'http://%s' "$address"
}

bridge_answers() {
    curl -sf -H "Host: $E2E_PUBLIC_HOST" "$BRIDGE_URL/"
}

make_track() {
    local file=$1 seconds=$2
    shift 2
    local args=() tag
    for tag in "$@"; do
        args+=(-metadata "$tag")
    done
    mkdir -p "$(dirname "$file")"
    ffmpeg -nostdin -loglevel error -y -f lavfi -i anullsrc=r=8000:cl=mono -t "$seconds" \
        "${args[@]}" -c:a flac -sample_fmt s16 "$file"
}

library_track() {
    local artist=$1 album=$2 number=$3 title=$4 seconds=$5
    shift 5
    make_track "$WORK/music/library/$artist/$album/$number - $title.flac" "$seconds" \
        "artist=$artist" "album_artist=$artist" "album=$album" "title=$title" "track=$number" "$@"
}

navidrome_scanned() {
    subsonic "$ADMIN" getScanStatus | jq -e '.scanStatus.scanning == false'
}

navidrome_has() {
    subsonic "$ALICE" search3 "query=$1" songCount=20 |
        jq -e --arg title "$1" '[.searchResult3.song[]? | select(.title == $title)] | length > 0'
}

song_id() {
    local answer
    answer=$(subsonic "$ALICE" search3 "query=$1" songCount=20)
    jq -er --arg title "$1" '[.searchResult3.song[]? | select(.title == $title)][0].id' <<<"$answer"
}

playlist_songs() {
    local answer
    answer=$(subsonic "$1" getPlaylist "id=$2")
    jq -c '[.playlist.entry[]?.id]' <<<"$answer"
}

json_list() {
    jq -nc '$ARGS.positional' --args "$@"
}

source_track() {
    jq -nc --arg id "$1" --arg name "$2" --arg artist "$3" --arg album "$4" --arg albumId "$5" \
        --argjson durationMs "$6" --argjson number "$7" --arg isrc "${8:-}" \
        '{id: $id, name: $name, artists: [$artist], album: $album, albumId: $albumId,
          durationMs: $durationMs, trackNumber: $number, discNumber: 1}
         + (if $isrc == "" then {} else {isrc: $isrc} end)'
}

alice_tracks() {
    source_track t0 "Bohemian Rhapsody" "Queen" "A Night at the Opera" e2e-album-opera 354947 11 GBUM71029604
    source_track t1 $'Don\xe2\x80\x99t Stop Me Now' "Queen" "Jazz" e2e-album-jazz 209413 12
    source_track t2 "Glory Box" "Portishead" "Dummy" "$DUMMY_GROUP" 306000 11
    source_track t3 "Roads" "Portishead" "Dummy" "$DUMMY_GROUP" 305000 8
    source_track t4 "Come as You Are" "Nirvana" "Nevermind" e2e-album-nevermind 218920 3
    source_track t5 "Get Lucky" "Daft Punk" "Random Access Memories" "$SKIPPED_GROUP" 369626 8
}

accent_tracks() {
    source_track a0 "Bohemian Rhapsody" "Queen" "A Night at the Opera" e2e-album-opera 354947 11 GBUM71029604
    source_track a1 $'Don\xe2\x80\x99t Stop Me Now' "Queen" "Jazz" e2e-album-jazz 209413 12
}

seed_session() {
    local uid=$1 id=$2 name=$3 session
    session=$(jq -sc --arg id "$id" --arg name "$name" '{
        spotifyPlaylistId: $id, spotifyPlaylistName: $name, tracks: ., skippedCount: 0,
        matches: [to_entries[] | {position: .key, spotifyTrack: .value, confidence: "none"}],
        albumGroups: [], albumRequests: []
    }')
    database playlistbridge -v uid="$uid" -v id="$id" -v session="$session" >/dev/null <<'SQL'
INSERT INTO playlist_session (uid, spotify_playlist_id, session) VALUES (:'uid', :'id', :'session'::jsonb);
INSERT INTO active_playlist (uid, spotify_playlist_id) VALUES (:'uid', :'id');
SQL
}

for tool in docker curl jq ffmpeg openssl; do
    command -v "$tool" >/dev/null || fail "$tool is not installed"
done

trap cleanup EXIT

step "Start from nothing"
compose down --volumes --remove-orphans >/dev/null 2>&1
rm -rf "$WORK"
mkdir -p "$WORK/music/library" "$WORK/music/lidarr" "$WORK/pgbouncer"
mkfifo "$WORK/pause"
cat >"$WORK/pgbouncer/pgbouncer.ini" <<'INI'
[databases]
playlistbridge = host=postgres port=5432 dbname=playlistbridge

[pgbouncer]
listen_addr = 0.0.0.0
listen_port = 5432
unix_socket_dir =
auth_type = scram-sha-256
auth_file = /etc/pgbouncer/userlist.txt
admin_users = playlistbridge
pool_mode = transaction
default_pool_size = 5
max_prepared_statements = 0
ignore_startup_parameters = extra_float_digits
INI
printf '"playlistbridge" "%s"\n' "$E2E_DB_PASSWORD" >"$WORK/pgbouncer/userlist.txt"
chmod 755 "$WORK" "$WORK/pgbouncer"
chmod 644 "$WORK/pgbouncer/pgbouncer.ini" "$WORK/pgbouncer/userlist.txt"

step "Create the starting library"
library_track "Queen" "A Night at the Opera" 11 "Bohemian Rhapsody" 354.9 "ISRC=GBUM71029604"
library_track "Queen" "Jazz" 12 "Don't Stop Me Now" 209.4
library_track "Nirvana" "Nevermind" 03 "Come as You Are" 2

step "Build and start the services"
compose build bridge
compose up -d --no-build
NAVIDROME_URL=$(published navidrome 4533)
LIDARR_URL=$(published lidarr 8686)
BRIDGE_URL=$(published bridge 8080)
wait_until "Navidrome answers" 120 curl -sf "$NAVIDROME_URL/ping"
wait_until "Lidarr answers" 180 curl -sf -H "x-api-key: $E2E_LIDARR_API_KEY" "$LIDARR_URL/api/v1/system/status"
wait_until "the bridge answers a probe with the public Host" 90 bridge_answers

step "Database behind PgBouncer"
pool=$(database pgbouncer -c 'SHOW CONFIG')
grep -q '^pool_mode|transaction|' <<<"$pool" || fail "PgBouncer is not in transaction mode"
pass "PgBouncer runs in transaction mode"
bridge_address=$(docker inspect -f '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' "$(compose ps -q bridge)")
clients=$(database pgbouncer -c 'SHOW CLIENTS')
grep -qF "|$bridge_address|" <<<"$clients" || fail "the bridge is not connected through PgBouncer"
pass "the bridge is connected through PgBouncer"
[ "$(database playlistbridge -c 'SELECT count(*) FROM flyway_schema_history WHERE success')" = 2 ] ||
    fail "the migrations did not run"
[ "$(database playlistbridge -c "SELECT current_setting('server_version_num')::int / 10000")" = 18 ] ||
    fail "the database is not PostgreSQL 18"
pass "both migrations ran on PostgreSQL 18"
seed_session "$(uid_of "$ALICE")" "$PLAYLIST_ID" "$PLAYLIST_NAME" < <(alice_tracks)
seed_session "$(uid_of "$ACCENT")" "$ACCENT_PLAYLIST_ID" "$ACCENT_PLAYLIST_NAME" < <(accent_tracks)
pass "the imported playlists are written to the database"

step "Configure Navidrome"
http 200 -H 'content-type: application/json' \
    --data "{\"username\":\"$ADMIN\",\"password\":\"$NAVIDROME_PASSWORD\"}" \
    "$NAVIDROME_URL/auth/createAdmin" >/dev/null
login=$(http 200 -H 'content-type: application/json' \
    --data "{\"username\":\"$ADMIN\",\"password\":\"$NAVIDROME_PASSWORD\"}" \
    "$NAVIDROME_URL/auth/login")
session_token=$(jq -er .token <<<"$login")
for user in "$ALICE" "$BOB" "$ACCENT" "$PLAIN"; do
    http 200 -H "x-nd-authorization: Bearer $session_token" -H 'content-type: application/json' \
        --data "{\"userName\":\"$user\",\"name\":\"$user\",\"password\":\"$(openssl rand -hex 16)\",\"isAdmin\":false}" \
        "$NAVIDROME_URL/api/user" >/dev/null
done
subsonic "$ADMIN" startScan fullScan=true >/dev/null
wait_until "Navidrome finished scanning" 120 navidrome_scanned
wait_until "Navidrome lists the library" 60 navidrome_has "Bohemian Rhapsody"
rhapsody=$(song_id "Bohemian Rhapsody")
stop_me=$(song_id "Don't Stop Me Now")
come=$(song_id "Come as You Are")
answer=$(http 200 -G --data-urlencode "u=$ALICE" -d v=1.16.1 -d c=e2e -d f=json "$NAVIDROME_URL/rest/ping")
check "Navidrome refuses the u parameter without the identity header" "$answer" '."subsonic-response".status == "failed"'
answer=$(http 200 -G -H "x-authentik-username: $ACCENT" --data-urlencode "u=$PLAIN" --data-urlencode "username=$ACCENT" \
    -d v=1.16.1 -d c=e2e -d f=json "$NAVIDROME_URL/rest/getUser")
check "Navidrome reads an accented user name sent as UTF-8 header bytes" "$answer" \
    '."subsonic-response" | .status == "ok" and .user.username == $user' --arg user "$ACCENT"

step "Configure Lidarr"
quality=$(lidarr 200 GET /qualityprofile | jq -er '.[] | select(.name == "Lossless") | .id')
metadata=$(lidarr 200 GET /metadataprofile | jq -er '.[] | select(.name == "Standard") | .id')
lidarr 201 POST /rootfolder "$(jq -nc --argjson q "$quality" --argjson m "$metadata" \
    '{name: "music", path: "/music", defaultQualityProfileId: $q, defaultMetadataProfileId: $m,
      defaultMonitorOption: "none", defaultNewItemMonitorOption: "none", defaultTags: []}')" >/dev/null
check "Lidarr can reach the root folder" "$(lidarr 200 GET /rootfolder)" \
    'length == 1 and .[0].path == "/music" and .[0].accessible'

step "Identity and isolation"
page=$(http 200 -H "Host: $E2E_PUBLIC_HOST" "$BRIDGE_URL/")
grep -q 'id="app"' <<<"$page" || fail "the web application is not served"
pass "the web application is served"
http 403 "$BRIDGE_URL/" >/dev/null
http 403 -H "x-authentik-uid: $(uid_of "$ALICE")" -H "x-authentik-username: $ALICE" "$BRIDGE_URL/api/status" >/dev/null
pass "requests with another Host are refused"
http 401 -H "Host: $E2E_PUBLIC_HOST" "$BRIDGE_URL/api/status" >/dev/null
http 401 -H "Host: $E2E_PUBLIC_HOST" "$BRIDGE_URL/api/session" >/dev/null
pass "requests without identity are refused"
outside=$(outsider -H "Host: $E2E_PUBLIC_HOST" -H "x-authentik-uid: $(uid_of "$ALICE")" \
    -H "x-authentik-username: $ALICE" http://bridge:8080/api/session)
[ "$outside" = 401 ] || fail "identity headers from an untrusted peer got $outside"
pass "identity headers from an untrusted peer are refused"
http 403 -H "Host: $E2E_API_HOST" -H "x-authentik-uid: $(uid_of "$ALICE")" \
    -H "x-authentik-username: $ALICE" "$BRIDGE_URL/api/session" >/dev/null
pass "the API address refuses identity headers without a token"
check "the owner sees the stored playlist" "$(browser "$ALICE" 200 GET /status)" \
    '.username == $user and .hasSession and .playlistName == $name and .spotifyConnected == false
        and .apiUrl == $api' --arg user "$ALICE" --arg name "$PLAYLIST_NAME" --arg api "https://$E2E_API_HOST"
check "a second user sees no playlist" "$(browser "$BOB" 200 GET /bridges)" 'length == 0'
check "a second user has no session" "$(browser "$BOB" 200 GET /session)" '. == null'
http 409 -H "Host: $E2E_PUBLIC_HOST" -H "x-authentik-uid: $(uid_of "$BOB")" -H "x-authentik-username: $BOB" \
    -H "X-Playlist-Id: $PLAYLIST_ID" "$BRIDGE_URL/api/session" >/dev/null
browser "$BOB" 400 POST /rematch >/dev/null
browser "$BOB" 400 POST /sync-preview >/dev/null
pass "a second user cannot read or change the first playlist"
browser "$ALICE" 409 GET /playlists >/dev/null
pass "Spotify is reported as not connected"

step "Create a token and use it"
created=$(browser "$ALICE" 200 POST /tokens '{"name":"Cadence"}')
TOKEN=$(jq -er .token <<<"$created")
token_id=$(jq -er .id <<<"$created")
[[ $TOKEN == pb_* ]] || fail "the token has no pb_ prefix"
pass "a token is created"
[ "$(database playlistbridge -v token="$TOKEN" <<<"SELECT count(*) FROM api_token t WHERE position(:'token' in t::text) > 0;")" = 0 ] ||
    fail "the database holds the token"
pass "the database does not hold the token"
check "the token identifies its owner at the API address" "$(app 200 GET /status)" \
    '.username == $user and .hasSession and (has("apiUrl") | not)' --arg user "$ALICE"
app 403 GET /tokens >/dev/null
app 403 GET /settings >/dev/null
http 401 -H "Host: $E2E_API_HOST" -H "Authorization: Bearer ${TOKEN}x" "$BRIDGE_URL/api/status" >/dev/null
pass "a wrong token and the browser-only routes are refused"
outside=$(outsider -H "Host: $E2E_API_HOST" -H "Authorization: Bearer $TOKEN" \
    -H "x-authentik-uid: $(uid_of "$BOB")" -H "x-authentik-username: $BOB" http://bridge:8080/api/session)
[ "$outside" = 200 ] || fail "the token from another address got $outside"
pass "the token works from any address"
check "identity headers beside a token are ignored" \
    "$(http 200 -H "Host: $E2E_API_HOST" -H "Authorization: Bearer $TOKEN" -H "x-authentik-uid: $(uid_of "$BOB")" \
        -H "x-authentik-username: $BOB" "$BRIDGE_URL/api/status")" '.username == $user' --arg user "$ALICE"
http 204 -X OPTIONS -H "Host: $E2E_API_HOST" -H 'Origin: https://other.example' \
    -H 'Access-Control-Request-Method: POST' "$BRIDGE_URL/api/rematch" >/dev/null
pass "the preflight is answered without authentication"

step "Match against Navidrome"
check "two songs are matched" "$(app 200 POST /rematch)" '.added == 2'
answer=$(app 200 GET /session)
check "two songs are matched for sure and one is doubtful" "$answer" '
    (.matches | map(.navidromeMatch.id) == [$a, $b, null, null, $c, null])
    and (.matches[0] | .confidence == "exact" and .matchMethod == "isrc")
    and (.matches[1] | .confidence == "high" and .doubtful != true)
    and (.matches[4] | .confidence == "low" and .doubtful)' \
    --arg a "$rhapsody" --arg b "$stop_me" --arg c "$come"
check "missing songs are grouped by album" "$answer" \
    '[.albumGroups[].spotifyAlbumId] == [$dummy, $ram] and (.albumGroups[0].tracks | length) == 2' \
    --arg dummy "$DUMMY_GROUP" --arg ram "$SKIPPED_GROUP"
check "the doubtful match is accepted" "$(app 200 POST /match-decision '{"position":4,"accepted":true}')" \
    '.matches[4].userAccepted == true'

step "Search for a release and select it"
answer=$(app 200 POST /search-albums "{\"groupId\":\"$DUMMY_GROUP\"}")
release=$(jq -er --arg artist "$PORTISHEAD" '
    [.candidates[] | select(.name == "Dummy" and .artistMbId == $artist and .type == "Album"
        and (.secondaryTypes // []) == [])][0].musicbrainzId' <<<"$answer") ||
    fail "the studio album Dummy was not found"
pass "the search offers the studio album"
answer=$(app 200 POST /track-list "{\"groupId\":\"$DUMMY_GROUP\",\"musicbrainzId\":\"$release\"}")
check "the song list of the release holds both missing songs" "$answer" \
    '[.songs[] | select(.state == "found" or .state == "probable") | .trackId] | contains(["t2", "t3"])'
edition=$(jq -er .editionId <<<"$answer")
check "the release is selected" \
    "$(app 200 POST /select-album "{\"groupId\":\"$DUMMY_GROUP\",\"musicbrainzId\":\"$release\"}")" \
    '.selectedCandidateId == $release' --arg release "$release"
check "the search by artist lists the album and keeps the choice" \
    "$(app 200 POST /search-albums "{\"groupId\":\"$DUMMY_GROUP\",\"mode\":\"artist\"}")" \
    '.lastSearch.mode == "artist" and .selectedCandidateId == $release
        and ([.candidates[].musicbrainzId] | index($release)) != null' --arg release "$release"
for reference in "$release" "https://musicbrainz.org/release/$edition"; do
    check "the search for $reference finds the release group" \
        "$(app 200 POST /search-albums "{\"groupId\":\"$DUMMY_GROUP\",\"mode\":\"mbid\",\"mbid\":\"$reference\"}")" \
        '.lastSearch == {mode: "mbid", found: 1} and .selectedCandidateId == $release
            and ([.candidates[].musicbrainzId] == [$release])' --arg release "$release"
done
app 400 POST /search-albums "{\"groupId\":\"$DUMMY_GROUP\",\"mode\":\"mbid\",\"mbid\":\"Dummy\"}" >/dev/null
check "an album unknown to Lidarr opens the add page" \
    "$(app 200 POST /lidarr-page "{\"groupId\":\"$DUMMY_GROUP\"}")" \
    '.url == "http://127.0.0.1:8686/add/search?term=lidarr:" + $release' --arg release "$release"
check "the other missing album is skipped" \
    "$(app 200 POST /skip-album "{\"groupId\":\"$SKIPPED_GROUP\",\"skipped\":true}")" '.skipped'

step "Confirm the request"
check "only the configured Lidarr options are offered" "$(app 200 GET /lidarr/options)" '
    (.rootFolders | map(.path) == ["/music"]) and (.qualityProfiles | map(.id) == [$q])
    and (.metadataProfiles | map(.id) == [$m])' --argjson q "$quality" --argjson m "$metadata"
root=$(lidarr 200 GET /rootfolder | jq -er '.[0].id')
app 200 POST /lidarr/options \
    "{\"rootFolderId\":$root,\"qualityProfileId\":$quality,\"metadataProfileId\":$metadata}" >/dev/null
summary=$(app 200 GET /confirm-summary)
check "the plan adds one artist and one album" "$summary" '
    (.albums | length) == 1 and .albums[0].action == "add_artist_and_search"
    and (.artistsToAdd | length) == 1 and .artistsToAdd[0].artistMbId == $artist
    and .artistsToAdd[0].rootFolder.path == "/music"
    and .artistsToAdd[0].qualityProfile.name == "Lossless"
    and .artistsToAdd[0].metadataProfile.name == "Standard"
    and .skippedGroupCount == 1' --arg artist "$PORTISHEAD"
plan=$(jq -c '{planId}' <<<"$summary")
browser "$BOB" 400 POST /confirm "$plan" >/dev/null
app 409 POST /confirm '{"planId":"outdated"}' >/dev/null
check "nothing is added before a valid confirmation" "$(lidarr 200 GET /artist)" 'length == 0'
check "the confirmation is accepted" "$(app 202 POST /confirm "$plan")" '.requests | length == 1'

request_run_ended() {
    app 200 GET /session | jq -e '.requesting == false'
}
wait_until "the request run ended" 660 request_run_ended
answer=$(app 200 GET /session)
check "the artist was added and the search sent" "$answer" '
    (has("requestError") | not) and (.requestedAlbums[0] | .step == "done" and .status == "searching"
        and .artistAdded and .lidarrArtistId > 0 and .lidarrAlbumId > 0 and .searchCommandId > 0
        and (has("message") | not) and (has("readError") | not))'
artist_id=$(jq -er '.requestedAlbums[0].lidarrArtistId' <<<"$answer")
album_id=$(jq -er '.requestedAlbums[0].lidarrAlbumId' <<<"$answer")
command_id=$(jq -er '.requestedAlbums[0].searchCommandId' <<<"$answer")

step "Check Lidarr"
artists=$(lidarr 200 GET /artist)
check "Lidarr holds the artist, unmonitored" "$artists" '
    length == 1 and (.[0] | .id == $id and .foreignArtistId == $artist and .monitored == false
        and .monitorNewItems == "none" and .qualityProfileId == $q and .metadataProfileId == $m
        and (.path | startswith("/music/")))' \
    --argjson id "$artist_id" --arg artist "$PORTISHEAD" --argjson q "$quality" --argjson m "$metadata"
artist_path=$(jq -er '.[0].path' <<<"$artists")
check "only the requested album is monitored" "$(lidarr 200 GET "/album?artistId=$artist_id")" \
    '[.[] | select(.monitored) | .foreignAlbumId] == [$release]' --arg release "$release"
check "an album Lidarr has opens its album page" \
    "$(app 200 POST /lidarr-page "{\"groupId\":\"$DUMMY_GROUP\"}")" \
    '.url == "http://127.0.0.1:8686/album/" + $release' --arg release "$release"
check "Lidarr received the album search" "$(lidarr 200 GET "/command/$command_id")" \
    '.name == "AlbumSearch" and .body.albumIds == [$id]' --argjson id "$album_id"

step "Restart the bridge"
compose restart bridge >/dev/null 2>&1
BRIDGE_URL=$(published bridge 8080)
wait_until "the restarted bridge answers" 90 bridge_answers
check "the session and the token survive the restart" "$(app 200 GET /session)" '
    .requestedAlbums[0].searchCommandId == $command and .matches[4].userAccepted == true' \
    --argjson command "$command_id"
app 202 POST /resume >/dev/null
wait_until "the resumed run ended" 120 request_run_ended
check "resuming sends no second search" "$(lidarr 200 GET /command)" \
    '[.[] | select(.name == "AlbumSearch")] | map(.id) == [$id]' --argjson id "$command_id"

step "Sync the playlist before the download"
preview=$(app 200 POST /sync-preview)
check "the preview creates a playlist with the three library songs" "$preview" '
    .mode == "create" and (.toAdd | map(.id)) == [$a, $b, $c]
    and (.missingTracks | map(.id)) == ["t2", "t3", "t5"] and (has("blocked") | not)' \
    --arg a "$rhapsody" --arg b "$stop_me" --arg c "$come"
answer=$(app 200 POST /sync "$(jq -c '{previewId}' <<<"$preview")")
check "the playlist is created" "$answer" '.status == "synced" and .matchedTracks == 3 and .warnings == []'
playlist=$(jq -er .playlistId <<<"$answer")
[ "$(playlist_songs "$ALICE" "$playlist")" = "$(json_list "$rhapsody" "$stop_me" "$come")" ] ||
    fail "Navidrome holds other songs than the first sync sent"
check "Navidrome shows the playlist to its owner" "$(subsonic "$ALICE" getPlaylist "id=$playlist")" \
    '.playlist.name == $name and .playlist.owner == $user' --arg name "$PLAYLIST_NAME" --arg user "$ALICE"
check "Navidrome does not list it for the second user" "$(subsonic "$BOB" getPlaylists)" \
    '[.playlists.playlist[]?] | length == 0'

step "Simulate the download"
album=$(lidarr 200 GET "/album/$album_id")
edition=$(jq -er '[.releases[] | select(.monitored)][0].foreignReleaseId' <<<"$album")
year=$(jq -er '.releaseDate[0:4]' <<<"$album")
tracks=$(lidarr 200 GET "/track?artistId=$artist_id&albumId=$album_id")
total=$(jq -er 'length' <<<"$tracks")
[ "$total" -gt 0 ] || fail "Lidarr lists no tracks for the album"
folder="$WORK/music/lidarr/${artist_path#/music/}/Dummy ($year)"
while IFS=$'\t' read -r number disc milliseconds recording release_track title; do
    seconds=$(jq -n --argjson ms "$milliseconds" '$ms / 1000')
    make_track "$folder/$(printf '%02d' "$number") - ${title//\//-}.flac" "$seconds" \
        "artist=Portishead" "album_artist=Portishead" "album=Dummy" "title=$title" \
        "track=$number" "tracktotal=$total" "disc=$disc" "date=$year" \
        "MUSICBRAINZ_ARTISTID=$PORTISHEAD" "MUSICBRAINZ_ALBUMARTISTID=$PORTISHEAD" \
        "MUSICBRAINZ_RELEASEGROUPID=$release" "MUSICBRAINZ_ALBUMID=$edition" \
        "MUSICBRAINZ_TRACKID=$recording" "MUSICBRAINZ_RELEASETRACKID=$release_track"
done < <(jq -r '.[] | [.absoluteTrackNumber, .mediumNumber, .duration, .foreignRecordingId,
    .foreignTrackId, .title] | @tsv' <<<"$tracks")
pass "wrote $total files for the requested album"
lidarr 201 POST /command "$(jq -nc --arg path "$artist_path" --argjson id "$artist_id" \
    '{name: "RescanFolders", folders: [$path], filter: "matched", addNewArtists: false, artistIds: [$id]}')" >/dev/null

lidarr_has_all_files() {
    lidarr 200 GET "/album/$album_id" |
        jq -e '.statistics.totalTrackCount > 0 and .statistics.trackFileCount >= .statistics.totalTrackCount'
}
wait_until "Lidarr imported every file" 240 lidarr_has_all_files
check "the bridge reports the album as completed" "$(app 200 GET /request-status)" '
    .[0] | .status == "completed" and .trackFileCount == $total and .totalTrackCount == $total
        and (has("readError") | not)' --argjson total "$total"

subsonic "$ADMIN" startScan fullScan=true >/dev/null
wait_until "Navidrome finished rescanning" 120 navidrome_scanned
wait_until "Navidrome lists the downloaded songs" 60 navidrome_has "Glory Box"
wait_until "Navidrome lists the whole download" 60 navidrome_has "Roads"
glory=$(song_id "Glory Box")
roads=$(song_id "Roads")

step "Sync the playlist after the download"
preview=$(app 200 POST /sync-preview)
check "the preview adds the downloaded songs" "$preview" '
    .mode == "update" and (.toAdd | map(.id)) == [$g, $r] and .toRemove == []
    and (.toKeep | map(.id)) == [$a, $b, $c] and (.missingTracks | map(.id)) == ["t5"]
    and (has("blocked") | not)' \
    --arg a "$rhapsody" --arg b "$stop_me" --arg c "$come" --arg g "$glory" --arg r "$roads"
answer=$(app 200 POST /sync "$(jq -c '{previewId}' <<<"$preview")")
check "the same playlist is updated" "$answer" \
    '.status == "synced" and .playlistId == $id and .matchedTracks == 5 and .warnings == []' --arg id "$playlist"
[ "$(playlist_songs "$ALICE" "$playlist")" = "$(json_list "$rhapsody" "$stop_me" "$glory" "$roads" "$come")" ] ||
    fail "Navidrome does not hold the songs in source order"
pass "Navidrome holds the five songs in source order"
preview=$(app 200 POST /sync-preview)
answer=$(app 200 POST /sync "$(jq -c '{previewId}' <<<"$preview")")
check "a repeated sync changes nothing" "$answer" '.status == "unchanged" and .playlistId == $id' --arg id "$playlist"
check "Navidrome holds one playlist" "$(subsonic "$ALICE" getPlaylists)" '.playlists.playlist | length == 1'
check "the playlist is up to date" "$(app 200 GET /bridges)" \
    '.[0] | .matchedCount == 5 and .completedCount == 1 and .attentionCount == 0 and .synced'

step "A user with an accented name"
check "the bridge keeps the accented name" "$(browser "$ACCENT" 200 GET /status)" \
    '.username == $user and .hasSession' --arg user "$ACCENT"
check "both songs are matched for the accented user" "$(browser "$ACCENT" 200 POST /rematch)" '.added == 2'
preview=$(browser "$ACCENT" 200 POST /sync-preview)
check "the preview creates a playlist" "$preview" '.mode == "create" and (has("blocked") | not)'
answer=$(browser "$ACCENT" 200 POST /sync "$(jq -c '{previewId}' <<<"$preview")")
check "the playlist of the accented user is created" "$answer" '.status == "synced" and .matchedTracks == 2'
accent_playlist=$(jq -er .playlistId <<<"$answer")
check "Navidrome gives it to exactly that user" "$(subsonic "$ACCENT" getPlaylist "id=$accent_playlist")" \
    '.playlist.owner == $user' --arg user "$ACCENT"
check "the user without the accent does not see it" "$(subsonic "$PLAIN" getPlaylists)" \
    '[.playlists.playlist[]?] | length == 0'
preview=$(browser "$ACCENT" 200 POST /sync-preview)
check "the accented user's playlist is recognised again" "$preview" \
    '.mode == "update" and .playlistId == $id and (has("blocked") | not)' --arg id "$accent_playlist"
accent_token=$(browser "$ACCENT" 200 POST /tokens '{"name":"Accent"}' | jq -er .token)
check "a token keeps the accented name" \
    "$(http 200 -H "Host: $E2E_API_HOST" -H "Authorization: Bearer $accent_token" "$BRIDGE_URL/api/status")" \
    '.username == $user' --arg user "$ACCENT"

step "Revoke the token"
check "the token is listed with its last use" "$(browser "$ALICE" 200 GET /tokens)" \
    'length == 1 and .[0].id == $id and .[0].name == "Cadence" and (.[0].lastUsedAt | type) == "string"' \
    --arg id "$token_id"
app 200 DELETE /tokens/current >/dev/null
app 401 GET /status >/dev/null
pass "a revoked token is refused"

step "Logs"
logs=$(compose logs --no-color bridge)
for secret in "$E2E_LIDARR_API_KEY" "$E2E_DB_PASSWORD" "$TOKEN" "$accent_token"; do
    if grep -qF "$secret" <<<"$logs"; then
        fail "the bridge logged a secret"
    fi
done
pass "the bridge log holds no API key, password or token"
