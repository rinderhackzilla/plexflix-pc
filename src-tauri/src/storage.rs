use std::{path::Path, ptr, slice, sync::Mutex};

use ed25519_dalek::SigningKey;
use rand_core::OsRng;
use rusqlite::{Connection, OptionalExtension, params};
use uuid::Uuid;
use windows_sys::Win32::{
    Foundation::{GetLastError, LocalFree},
    Security::Cryptography::{
        CRYPT_INTEGER_BLOB, CRYPTPROTECT_UI_FORBIDDEN, CryptProtectData, CryptUnprotectData,
    },
};
use zeroize::{Zeroize, Zeroizing};

pub(crate) struct Store(Mutex<Connection>);
pub(crate) type Result<T> = std::result::Result<T, Box<dyn std::error::Error + Send + Sync>>;

impl Store {
    pub(crate) fn open(path: &Path) -> Result<Self> {
        let mut connection = Connection::open(path)?;
        let tx = connection.transaction()?;
        let version: u32 = tx.pragma_query_value(None, "user_version", |row| row.get(0))?;
        if version > 3 {
            return Err("unsupported database schema version".into());
        }
        if version < 1 {
            tx.execute_batch(include_str!("../migrations/001-foundation.sql"))?;
        }
        if version < 2 {
            tx.execute_batch(include_str!("../migrations/002-remembered-profile.sql"))?;
        }
        if version < 3 {
            tx.execute_batch(include_str!("../migrations/003-seerr-connection.sql"))?;
        }
        tx.pragma_update(None, "user_version", 3)?;
        tx.commit()?;
        Ok(Self(Mutex::new(connection)))
    }

    pub(crate) fn identity(&self) -> Result<(String, SigningKey)> {
        let connection = self.0.lock().map_err(|_| "database unavailable")?;
        let saved: Option<(String, Vec<u8>)> = connection
            .query_row(
                "SELECT client_id, protected_device_key FROM installation WHERE singleton = 1",
                [],
                |row| Ok((row.get(0)?, row.get(1)?)),
            )
            .optional()?;
        match saved {
            Some((id, ciphertext)) => {
                let bytes = dpapi(&ciphertext, false)?;
                Ok((id, SigningKey::from_bytes(bytes.as_slice().try_into()?)))
            }
            None => {
                let id = Uuid::new_v4().to_string();
                let key = SigningKey::generate(&mut OsRng);
                let bytes = Zeroizing::new(key.to_bytes());
                let ciphertext = dpapi(bytes.as_ref(), true)?;
                connection.execute(
                    "INSERT INTO installation VALUES (1, ?1, ?2, NULL)",
                    params![id, ciphertext.as_slice()],
                )?;
                Ok((id, key))
            }
        }
    }

    pub(crate) fn account_token(&self) -> Result<Option<Zeroizing<String>>> {
        let connection = self.0.lock().map_err(|_| "database unavailable")?;
        let bytes: Option<Vec<u8>> = connection.query_row(
            "SELECT protected_account_token FROM installation WHERE singleton = 1",
            [],
            |row| row.get(0),
        )?;
        bytes
            .map(|value| {
                let plaintext = dpapi(&value, false)?;
                Ok(Zeroizing::new(std::str::from_utf8(&plaintext)?.to_owned()))
            })
            .transpose()
    }

    pub(crate) fn set_account_token(&self, token: Option<&str>) -> Result<()> {
        let ciphertext = token
            .map(|token| dpapi(token.as_bytes(), true))
            .transpose()?;
        let connection = self.0.lock().map_err(|_| "database unavailable")?;
        connection.execute(
            "UPDATE installation SET protected_account_token = ?1 WHERE singleton = 1",
            [ciphertext.as_ref().map(|value| value.as_slice())],
        )?;
        Ok(())
    }

    pub(crate) fn preferred_server(&self, account: &str, profile: &str) -> Result<Option<String>> {
        let connection = self.0.lock().map_err(|_| "database unavailable")?;
        Ok(connection
            .query_row(
                "SELECT server_id FROM server_preference WHERE account_id = ?1 AND profile_id = ?2",
                params![account, profile],
                |row| row.get(0),
            )
            .optional()?)
    }

    pub(crate) fn remember_server(&self, account: &str, profile: &str, server: &str) -> Result<()> {
        let connection = self.0.lock().map_err(|_| "database unavailable")?;
        connection.execute(
            "INSERT INTO server_preference VALUES (?1, ?2, ?3)
             ON CONFLICT(account_id, profile_id) DO UPDATE SET server_id = excluded.server_id",
            params![account, profile, server],
        )?;
        Ok(())
    }

    pub(crate) fn remembered_profile(&self, account: &str) -> Result<Option<String>> {
        let connection = self.0.lock().map_err(|_| "database unavailable")?;
        Ok(connection
            .query_row(
                "SELECT profile_id FROM remembered_profile WHERE account_id = ?1",
                params![account],
                |row| row.get(0),
            )
            .optional()?)
    }

    /// Remembers the profile to open on the next start, or forgets it with `None`.
    pub(crate) fn set_remembered_profile(
        &self,
        account: &str,
        profile: Option<&str>,
    ) -> Result<()> {
        let connection = self.0.lock().map_err(|_| "database unavailable")?;
        match profile {
            Some(profile) => connection.execute(
                "INSERT INTO remembered_profile VALUES (?1, ?2)
                 ON CONFLICT(account_id) DO UPDATE SET profile_id = excluded.profile_id",
                params![account, profile],
            )?,
            None => connection.execute(
                "DELETE FROM remembered_profile WHERE account_id = ?1",
                params![account],
            )?,
        };
        Ok(())
    }

    pub(crate) fn forget_remembered_profiles(&self) -> Result<()> {
        let connection = self.0.lock().map_err(|_| "database unavailable")?;
        connection.execute("DELETE FROM remembered_profile", [])?;
        Ok(())
    }

    /// The saved Requests endpoint of a Plex account and whether its
    /// cleartext connection was confirmed.
    pub(crate) fn seerr_connection(&self, account: &str) -> Result<Option<SavedSeerr>> {
        let connection = self.0.lock().map_err(|_| "database unavailable")?;
        let bytes: Option<Vec<u8>> = connection
            .query_row(
                "SELECT protected_endpoint FROM seerr_connection WHERE account_id = ?1",
                params![account],
                |row| row.get(0),
            )
            .optional()?;
        bytes
            .map(|value| Ok(serde_json::from_slice(&dpapi(&value, false)?)?))
            .transpose()
    }

    /// Saves the Requests endpoint of a Plex account, or forgets it with
    /// `None`. Either way the saved sessions of that account are removed,
    /// because they belong to the previous endpoint.
    pub(crate) fn set_seerr_connection(
        &self,
        account: &str,
        saved: Option<&SavedSeerr>,
    ) -> Result<()> {
        let ciphertext = saved
            .map(|saved| -> Result<_> {
                let plaintext = Zeroizing::new(serde_json::to_vec(saved)?);
                dpapi(&plaintext, true)
            })
            .transpose()?;
        let mut connection = self.0.lock().map_err(|_| "database unavailable")?;
        let tx = connection.transaction()?;
        tx.execute(
            "DELETE FROM seerr_session WHERE account_id = ?1",
            params![account],
        )?;
        match ciphertext {
            Some(ciphertext) => tx.execute(
                "INSERT INTO seerr_connection VALUES (?1, ?2)
                 ON CONFLICT(account_id) DO UPDATE SET protected_endpoint = excluded.protected_endpoint",
                params![account, ciphertext.as_slice()],
            )?,
            None => tx.execute(
                "DELETE FROM seerr_connection WHERE account_id = ?1",
                params![account],
            )?,
        };
        tx.commit()?;
        Ok(())
    }

    pub(crate) fn seerr_session(
        &self,
        account: &str,
        profile: &str,
    ) -> Result<Option<Zeroizing<String>>> {
        let connection = self.0.lock().map_err(|_| "database unavailable")?;
        let bytes: Option<Vec<u8>> = connection
            .query_row(
                "SELECT protected_cookie FROM seerr_session WHERE account_id = ?1 AND profile_id = ?2",
                params![account, profile],
                |row| row.get(0),
            )
            .optional()?;
        bytes
            .map(|value| {
                let plaintext = dpapi(&value, false)?;
                Ok(Zeroizing::new(std::str::from_utf8(&plaintext)?.to_owned()))
            })
            .transpose()
    }

    /// Saves the Requests session cookie of a profile, or forgets it with
    /// `None`. A cookie is saved only while the account has an endpoint.
    pub(crate) fn set_seerr_session(
        &self,
        account: &str,
        profile: &str,
        cookie: Option<&str>,
    ) -> Result<()> {
        let ciphertext = cookie
            .map(|cookie| dpapi(cookie.as_bytes(), true))
            .transpose()?;
        let connection = self.0.lock().map_err(|_| "database unavailable")?;
        match ciphertext {
            Some(ciphertext) => connection.execute(
                "INSERT INTO seerr_session
                 SELECT ?1, ?2, ?3 WHERE EXISTS
                     (SELECT 1 FROM seerr_connection WHERE account_id = ?1)
                 ON CONFLICT(account_id, profile_id) DO UPDATE SET protected_cookie = excluded.protected_cookie",
                params![account, profile, ciphertext.as_slice()],
            )?,
            None => connection.execute(
                "DELETE FROM seerr_session WHERE account_id = ?1 AND profile_id = ?2",
                params![account, profile],
            )?,
        };
        Ok(())
    }

    /// Forgets every saved Requests endpoint and session (Plex sign-out).
    pub(crate) fn forget_seerr(&self) -> Result<()> {
        let mut connection = self.0.lock().map_err(|_| "database unavailable")?;
        let tx = connection.transaction()?;
        tx.execute("DELETE FROM seerr_session", [])?;
        tx.execute("DELETE FROM seerr_connection", [])?;
        tx.commit()?;
        Ok(())
    }
}

/// A saved Requests endpoint. `confirmed` records the cleartext warning the
/// user confirmed for exactly this endpoint (ADR-006).
#[derive(Debug, Clone, PartialEq, Eq, serde::Serialize, serde::Deserialize)]
pub(crate) struct SavedSeerr {
    pub endpoint: String,
    pub confirmed: bool,
}

fn dpapi(input: &[u8], protect: bool) -> Result<Zeroizing<Vec<u8>>> {
    let input = CRYPT_INTEGER_BLOB {
        cbData: input.len().try_into()?,
        pbData: input.as_ptr().cast_mut(),
    };
    let mut output = CRYPT_INTEGER_BLOB::default();
    // Both calls allocate the output with LocalAlloc. DPAPI reads the input blob.
    unsafe {
        let ok = if protect {
            CryptProtectData(
                &input,
                ptr::null(),
                ptr::null(),
                ptr::null(),
                ptr::null(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut output,
            )
        } else {
            CryptUnprotectData(
                &input,
                ptr::null_mut(),
                ptr::null(),
                ptr::null(),
                ptr::null(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut output,
            )
        };
        if ok == 0 {
            return Err(std::io::Error::from_raw_os_error(GetLastError() as i32).into());
        }
        let bytes = slice::from_raw_parts_mut(output.pbData, output.cbData as usize);
        let copy = Zeroizing::new(bytes.to_vec());
        bytes.zeroize();
        LocalFree(output.pbData.cast());
        Ok(copy)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn migration_and_dpapi_survive_reopen() {
        let path = std::env::temp_dir().join(format!("plexflix-{}.db", Uuid::new_v4()));
        let token = "plexflix-test-secret-01";
        let (id, key) = {
            let store = Store::open(&path).unwrap();
            let identity = store.identity().unwrap();
            store.set_account_token(Some(token)).unwrap();
            store
                .remember_server("account-a", "profile-a", "server-a")
                .unwrap();
            identity
        };
        let bytes = std::fs::read(&path).unwrap();
        assert!(
            !bytes
                .windows(token.len())
                .any(|window| window == token.as_bytes())
        );
        {
            let store = Store::open(&path).unwrap();
            let (new_id, new_key) = store.identity().unwrap();
            assert_eq!(id, new_id);
            assert_eq!(key.verifying_key(), new_key.verifying_key());
            assert_eq!(store.account_token().unwrap().unwrap().as_str(), token);
            assert_eq!(
                store
                    .preferred_server("account-a", "profile-a")
                    .unwrap()
                    .as_deref(),
                Some("server-a")
            );
            assert!(
                store
                    .preferred_server("account-a", "profile-b")
                    .unwrap()
                    .is_none()
            );
            store.set_account_token(None).unwrap();
            assert!(store.account_token().unwrap().is_none());
        }
        std::fs::remove_file(path).unwrap();
    }

    #[test]
    fn version_one_database_gains_remembered_profile() {
        let path = std::env::temp_dir().join(format!("plexflix-{}.db", Uuid::new_v4()));
        {
            let connection = Connection::open(&path).unwrap();
            connection
                .execute_batch(include_str!("../migrations/001-foundation.sql"))
                .unwrap();
            connection.pragma_update(None, "user_version", 1).unwrap();
        }
        {
            let store = Store::open(&path).unwrap();
            assert!(store.remembered_profile("account-a").unwrap().is_none());
            store
                .set_remembered_profile("account-a", Some("profile-a"))
                .unwrap();
            store
                .set_remembered_profile("account-a", Some("profile-b"))
                .unwrap();
            store
                .set_remembered_profile("account-c", Some("profile-c"))
                .unwrap();
        }
        {
            let store = Store::open(&path).unwrap();
            assert_eq!(
                store.remembered_profile("account-a").unwrap().as_deref(),
                Some("profile-b")
            );
            store.set_remembered_profile("account-a", None).unwrap();
            assert!(store.remembered_profile("account-a").unwrap().is_none());
            assert!(store.remembered_profile("account-c").unwrap().is_some());
            store.forget_remembered_profiles().unwrap();
            assert!(store.remembered_profile("account-c").unwrap().is_none());
        }
        std::fs::remove_file(path).unwrap();
    }

    #[test]
    fn version_two_database_keeps_requests_connections_per_account_and_profile() {
        let path = std::env::temp_dir().join(format!("plexflix-{}.db", Uuid::new_v4()));
        {
            let connection = Connection::open(&path).unwrap();
            connection
                .execute_batch(include_str!("../migrations/001-foundation.sql"))
                .unwrap();
            connection
                .execute_batch(include_str!("../migrations/002-remembered-profile.sql"))
                .unwrap();
            connection.pragma_update(None, "user_version", 2).unwrap();
            connection
                .execute(
                    "INSERT INTO remembered_profile VALUES ('account-a', 'profile-a')",
                    [],
                )
                .unwrap();
        }
        let saved = SavedSeerr {
            endpoint: "http://192.168.1.20:5055/".into(),
            confirmed: true,
        };
        {
            let store = Store::open(&path).unwrap();
            // Earlier data is kept.
            assert_eq!(
                store.remembered_profile("account-a").unwrap().as_deref(),
                Some("profile-a")
            );
            // No session without an endpoint.
            store
                .set_seerr_session("account-a", "profile-a", Some("connect.sid=orphan"))
                .unwrap();
            assert!(
                store
                    .seerr_session("account-a", "profile-a")
                    .unwrap()
                    .is_none()
            );
            store
                .set_seerr_connection("account-a", Some(&saved))
                .unwrap();
            store
                .set_seerr_session("account-a", "profile-a", Some("connect.sid=first"))
                .unwrap();
            store
                .set_seerr_session("account-a", "profile-b", Some("connect.sid=second"))
                .unwrap();
        }
        let bytes = std::fs::read(&path).unwrap();
        for secret in ["connect.sid=first", "192.168.1.20"] {
            assert!(
                !bytes
                    .windows(secret.len())
                    .any(|window| window == secret.as_bytes())
            );
        }
        {
            let store = Store::open(&path).unwrap();
            assert_eq!(
                store.seerr_connection("account-a").unwrap(),
                Some(saved.clone())
            );
            assert!(store.seerr_connection("account-b").unwrap().is_none());
            assert_eq!(
                store
                    .seerr_session("account-a", "profile-b")
                    .unwrap()
                    .map(|cookie| cookie.to_string()),
                Some("connect.sid=second".into())
            );
            store
                .set_seerr_session("account-a", "profile-b", None)
                .unwrap();
            assert!(
                store
                    .seerr_session("account-a", "profile-b")
                    .unwrap()
                    .is_none()
            );
            // A new endpoint drops the sessions of the old one.
            store
                .set_seerr_connection("account-a", Some(&saved))
                .unwrap();
            assert!(
                store
                    .seerr_session("account-a", "profile-a")
                    .unwrap()
                    .is_none()
            );
            store
                .set_seerr_session("account-a", "profile-a", Some("connect.sid=third"))
                .unwrap();
            store.forget_seerr().unwrap();
            assert!(store.seerr_connection("account-a").unwrap().is_none());
            assert!(
                store
                    .seerr_session("account-a", "profile-a")
                    .unwrap()
                    .is_none()
            );
        }
        let version: u32 = Connection::open(&path)
            .unwrap()
            .pragma_query_value(None, "user_version", |row| row.get(0))
            .unwrap();
        assert_eq!(version, 3);
        std::fs::remove_file(path).unwrap();
    }
}
