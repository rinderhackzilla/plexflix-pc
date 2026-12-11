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
        if version > 2 {
            return Err("unsupported database schema version".into());
        }
        if version < 1 {
            tx.execute_batch(include_str!("../migrations/001-foundation.sql"))?;
        }
        if version < 2 {
            tx.execute_batch(include_str!("../migrations/002-remembered-profile.sql"))?;
        }
        tx.pragma_update(None, "user_version", 2)?;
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
}
