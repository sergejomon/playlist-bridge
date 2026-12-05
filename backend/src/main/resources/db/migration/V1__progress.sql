CREATE TABLE playlist_session (
    uid text NOT NULL,
    spotify_playlist_id text NOT NULL,
    added bigint GENERATED ALWAYS AS IDENTITY,
    session jsonb NOT NULL,
    PRIMARY KEY (uid, spotify_playlist_id)
);

CREATE TABLE active_playlist (
    uid text PRIMARY KEY,
    spotify_playlist_id text
);

CREATE TABLE playlist_link (
    uid text NOT NULL,
    position integer NOT NULL,
    link jsonb NOT NULL,
    PRIMARY KEY (uid, position)
);
