-- Requests (Seerr/Jellyseerr) connection kept across restarts (owner decision
-- 2026-12-12). The endpoint and its cleartext confirmation are one DPAPI
-- blob per Plex account; each Plex profile keeps its own DPAPI-protected
-- session cookie for that endpoint.
CREATE TABLE seerr_connection (
    account_id TEXT PRIMARY KEY,
    protected_endpoint BLOB NOT NULL
);

CREATE TABLE seerr_session (
    account_id TEXT NOT NULL,
    profile_id TEXT NOT NULL,
    protected_cookie BLOB NOT NULL,
    PRIMARY KEY (account_id, profile_id)
);
