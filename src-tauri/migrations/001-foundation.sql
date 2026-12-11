CREATE TABLE installation (
    singleton INTEGER PRIMARY KEY CHECK (singleton = 1),
    client_id TEXT NOT NULL,
    protected_device_key BLOB NOT NULL,
    protected_account_token BLOB
);

CREATE TABLE server_preference (
    account_id TEXT NOT NULL,
    profile_id TEXT NOT NULL,
    server_id TEXT NOT NULL,
    PRIMARY KEY (account_id, profile_id)
);
