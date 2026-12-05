CREATE TABLE api_token (
    id text PRIMARY KEY,
    uid text NOT NULL,
    username text NOT NULL,
    name text NOT NULL,
    hash text NOT NULL UNIQUE,
    created timestamptz NOT NULL,
    last_used timestamptz
);

CREATE INDEX api_token_uid ON api_token (uid);
