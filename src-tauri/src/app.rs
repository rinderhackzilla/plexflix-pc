use std::{
    sync::Arc,
    time::{Duration, Instant},
};

use serde::Serialize;
use tokio::sync::Mutex;
use uuid::Uuid;
use zeroize::Zeroizing;

use crate::{
    plex::{self, Library, Pin, Plex, Profile, Server, SignInMethod},
    storage::Store,
};

pub(crate) struct App {
    plex: Plex,
    store: Arc<Store>,
    session: Mutex<Session>,
}

#[derive(Default)]
struct Session {
    token: Option<Zeroizing<String>>,
    account: Option<String>,
    profiles: Vec<Profile>,
    active_profile: Option<String>,
    servers: Vec<Server>,
    active_server: Option<String>,
    libraries: Vec<Library>,
    pending: Option<Pending>,
}

struct Pending {
    id: String,
    pin: Pin,
    expires: Instant,
    poll_after: Instant,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Snapshot {
    signed_in: bool,
    profiles: Vec<Profile>,
    active_profile: Option<String>,
    servers: Vec<ServerSummary>,
    active_server: Option<String>,
    libraries: Vec<LibrarySummary>,
}

#[derive(Serialize)]
struct ServerSummary {
    id: String,
    name: String,
}

#[derive(Serialize)]
struct LibrarySummary {
    id: String,
    title: String,
    kind: String,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Attempt {
    pub(crate) id: String,
    #[serde(skip)]
    pub(crate) browser_url: Option<String>,
    short_code: Option<String>,
    qr_url: Option<String>,
    expires_in: u64,
}

pub(crate) type Result<T> = std::result::Result<T, String>;

impl Session {
    fn snapshot(&self) -> Snapshot {
        Snapshot {
            signed_in: self.token.is_some(),
            profiles: self.profiles.clone(),
            active_profile: self.active_profile.clone(),
            servers: self
                .servers
                .iter()
                .map(|server| ServerSummary {
                    id: server.id.clone(),
                    name: server.name.clone(),
                })
                .collect(),
            active_server: self.active_server.clone(),
            libraries: self
                .libraries
                .iter()
                .map(|library| LibrarySummary {
                    id: library.id.clone(),
                    title: library.title.clone(),
                    kind: library.kind.clone(),
                })
                .collect(),
        }
    }

    fn clear_profile(&mut self) {
        self.active_profile = None;
        self.servers.clear();
        self.active_server = None;
        self.libraries.clear();
    }
}

impl App {
    pub(crate) fn open(folder: &std::path::Path) -> std::io::Result<Self> {
        std::fs::create_dir_all(folder)?;
        let store = Store::open(&folder.join("plexflix.db")).map_err(std::io::Error::other)?;
        let (id, key) = store.identity().map_err(std::io::Error::other)?;
        let session = Session {
            token: store.account_token().map_err(std::io::Error::other)?,
            ..Session::default()
        };
        Ok(Self {
            plex: Plex::new(id, key).map_err(std::io::Error::other)?,
            store: Arc::new(store),
            session: Mutex::new(session),
        })
    }

    async fn save_token(&self, token: Option<Zeroizing<String>>) -> Result<()> {
        let store = self.store.clone();
        tokio::task::spawn_blocking(move || {
            store.set_account_token(token.as_deref().map(String::as_str))
        })
        .await
        .map_err(|_| storage_error())?
        .map_err(|_| storage_error())
    }

    async fn refresh_identity(&self, session: &mut Session) -> Result<()> {
        let token = session.token.as_ref().ok_or("Sign in to Plex first.")?;
        let account = match self.plex.account(token).await {
            Ok(account) => account,
            Err(plex::Error::Unauthorized) => {
                let refreshed = match self.plex.refresh().await {
                    Ok(token) => token,
                    Err(
                        plex::Error::Unauthorized | plex::Error::Forbidden | plex::Error::Expired,
                    ) => {
                        self.save_token(None).await?;
                        *session = Session::default();
                        return Err("The Plex session expired. Sign in again.".into());
                    }
                    Err(error) => return Err(plex_error(error)),
                };
                let account = self.plex.account(&refreshed).await.map_err(plex_error)?;
                self.save_token(Some(refreshed.clone())).await?;
                session.token = Some(refreshed);
                account
            }
            Err(error) => return Err(plex_error(error)),
        };
        let token = session.token.as_ref().ok_or("Sign in to Plex first.")?;
        let profiles = self.plex.profiles(token).await.map_err(plex_error)?;
        if session.account.as_ref() != Some(&account.uuid)
            || session
                .active_profile
                .as_ref()
                .is_some_and(|id| !profiles.iter().any(|profile| &profile.uuid == id))
        {
            session.clear_profile();
        }
        session.account = Some(account.uuid);
        session.profiles = profiles;
        Ok(())
    }

    async fn validate_new_credential(
        &self,
        token: &str,
    ) -> std::result::Result<(plex::Account, Vec<Profile>), plex::Error> {
        // The freshly claimed PIN can yield a token before Plex accepts it on
        // the account and Home endpoints. Retry the new token without renewing it.
        let mut delays = [350, 750, 1500].into_iter();
        loop {
            let result = async {
                let account = self.plex.account(token).await?;
                let profiles = self.plex.profiles(token).await?;
                Ok((account, profiles))
            }
            .await;
            match (result, delays.next()) {
                (Err(plex::Error::Unauthorized), Some(delay)) => {
                    tokio::time::sleep(Duration::from_millis(delay)).await
                }
                (result, _) => return result,
            }
        }
    }

    async fn load_server(&self, session: &mut Session, id: &str) -> Result<()> {
        let server = session
            .servers
            .iter()
            .find(|server| server.id == id)
            .ok_or("Server is unavailable for this profile.")?;
        let libraries = self.plex.libraries(server).await.map_err(plex_error)?;
        let (account, profile) = (
            session
                .account
                .clone()
                .ok_or("Refresh your Plex session first.")?,
            session
                .active_profile
                .clone()
                .ok_or("Select a Plex profile first.")?,
        );
        let store = self.store.clone();
        let server_id = id.to_owned();
        tokio::task::spawn_blocking(move || store.remember_server(&account, &profile, &server_id))
            .await
            .map_err(|_| storage_error())?
            .map_err(|_| storage_error())?;
        session.active_server = Some(id.to_owned());
        session.libraries = libraries;
        Ok(())
    }
}

/// The remembered profile opens by itself only while it still exists and has
/// no PIN; otherwise the profile picker is shown.
fn auto_profile(remembered: Option<&str>, profiles: &[Profile]) -> Option<String> {
    let id = remembered?;
    profiles
        .iter()
        .find(|profile| profile.uuid == id && !profile.pin_required)
        .map(|profile| profile.uuid.clone())
}

fn plex_error(error: plex::Error) -> String {
    error.message()
}

fn storage_error() -> String {
    "Could not update protected local storage.".into()
}

impl App {
    async fn select_profile(&self, session: &mut Session, id: &str, pin: &str) -> Result<()> {
        let profile = session
            .profiles
            .iter()
            .find(|profile| profile.uuid == id)
            .ok_or("Plex profile unavailable.")?;
        let pin_required = profile.pin_required;
        if pin_required && (pin.len() != 4 || !pin.bytes().all(|byte| byte.is_ascii_digit())) {
            return Err("Enter the four-digit Plex Home PIN.".into());
        }
        let token = session.token.as_ref().ok_or("Sign in to Plex first.")?;
        let account = session
            .account
            .clone()
            .ok_or("Refresh your Plex session first.")?;
        // Plex already authenticated this identity. Switching the unprotected
        // primary profile can return a credential Plex then rejects for resources.
        let switched_token = if id == account && !pin_required {
            None
        } else {
            Some(
                self.plex
                    .switch_profile(token, id, pin)
                    .await
                    .map_err(plex_error)?,
            )
        };
        let profile_token = switched_token.as_ref().unwrap_or(token);
        let servers = self.plex.servers(profile_token).await.map_err(plex_error)?;
        let store = self.store.clone();
        let profile_id = id.to_owned();
        // Only an unprotected profile opens by itself on the next start; choosing
        // a protected profile forgets the remembered one so the picker appears.
        let preferred = tokio::task::spawn_blocking(move || {
            let remembered = (!pin_required).then_some(profile_id.as_str());
            store.set_remembered_profile(&account, remembered)?;
            store.preferred_server(&account, &profile_id)
        })
        .await
        .map_err(|_| storage_error())?
        .map_err(|_| storage_error())?;
        session.clear_profile();
        session.active_profile = Some(id.to_owned());
        session.servers = servers;
        if let Some(server) =
            preferred.filter(|id| session.servers.iter().any(|server| &server.id == id))
        {
            // Keep the new profile accessible when its last server is currently offline.
            let _ = self.load_server(session, &server).await;
        }
        Ok(())
    }

    pub(crate) async fn snapshot(&self) -> Result<Snapshot> {
        Ok(self.session.lock().await.snapshot())
    }

    pub(crate) async fn begin_sign_in(&self, method: SignInMethod) -> Result<Attempt> {
        let mut session = self.session.lock().await;
        if session.token.is_some() {
            return Err("Sign out before connecting another Plex account.".into());
        }
        session.pending = None;
        let pin = self.plex.create_pin().await.map_err(plex_error)?;
        let url = Plex::authorize_url(method, &pin.code);
        let (short_code, qr_url, browser_url) = match method {
            SignInMethod::Qr => (Some(pin.code.clone()), Some(url), None),
            SignInMethod::Browser => (Some(pin.code.clone()), None, Some(url)),
        };
        let id = Uuid::new_v4().to_string();
        let expires_in = pin.expires_in.min(900);
        let now = Instant::now();
        session.pending = Some(Pending {
            id: id.clone(),
            pin,
            expires: now + Duration::from_secs(expires_in),
            poll_after: now,
        });
        Ok(Attempt {
            id,
            short_code,
            qr_url,
            browser_url,
            expires_in,
        })
    }

    pub(crate) async fn poll_sign_in(&self, id: String) -> Result<Option<Snapshot>> {
        let mut session = self.session.lock().await;
        let pending = session
            .pending
            .as_mut()
            .filter(|pending| pending.id == id)
            .ok_or("Sign-in attempt is no longer active.")?;
        let now = Instant::now();
        if now >= pending.expires {
            session.pending = None;
            return Err(plex_error(plex::Error::Expired));
        }
        if now < pending.poll_after {
            return Ok(None);
        }
        pending.poll_after = now + Duration::from_secs(3);
        match self.plex.poll(&pending.pin).await {
            Ok(Some(token)) => {
                let (account, profiles) = self
                    .validate_new_credential(&token)
                    .await
                    .map_err(plex_error)?;
                self.save_token(Some(token.clone())).await?;
                session.token = Some(token);
                session.account = Some(account.uuid);
                session.profiles = profiles;
                session.pending = None;
                Ok(Some(session.snapshot()))
            }
            Ok(None) => Ok(None),
            Err(plex::Error::RateLimited) => {
                pending.poll_after = Instant::now() + Duration::from_secs(15);
                Ok(None)
            }
            // A server-side failure while polling is transient, as before.
            Err(plex::Error::Unreachable | plex::Error::Status(500..)) => {
                pending.poll_after = Instant::now() + Duration::from_secs(6);
                Ok(None)
            }
            Err(error) => Err(plex_error(error)),
        }
    }

    pub(crate) async fn cancel_sign_in(&self, id: String) -> Result<()> {
        let mut session = self.session.lock().await;
        if session
            .pending
            .as_ref()
            .is_some_and(|pending| pending.id == id)
        {
            session.pending = None;
        }
        Ok(())
    }

    pub(crate) async fn refresh_session(&self) -> Result<Snapshot> {
        let mut session = self.session.lock().await;
        self.refresh_identity(&mut session).await?;
        Ok(session.snapshot())
    }

    pub(crate) async fn switch_profile(&self, id: String, pin: String) -> Result<Snapshot> {
        let pin = Zeroizing::new(pin);
        let mut session = self.session.lock().await;
        self.select_profile(&mut session, &id, &pin).await?;
        Ok(session.snapshot())
    }

    /// Startup path: revalidate the account, then open the remembered
    /// unprotected profile. Falls back to the profile picker if it cannot open.
    pub(crate) async fn resume_session(&self) -> Result<Snapshot> {
        let mut session = self.session.lock().await;
        self.refresh_identity(&mut session).await?;
        if session.active_profile.is_none()
            && let Some(account) = session.account.clone()
        {
            let store = self.store.clone();
            let remembered =
                tokio::task::spawn_blocking(move || store.remembered_profile(&account))
                    .await
                    .ok()
                    .and_then(|result| result.ok())
                    .flatten();
            if let Some(id) = auto_profile(remembered.as_deref(), &session.profiles) {
                let _ = self.select_profile(&mut session, &id, "").await;
            }
        }
        Ok(session.snapshot())
    }

    pub(crate) async fn select_server(&self, id: String) -> Result<Snapshot> {
        let mut session = self.session.lock().await;
        self.load_server(&mut session, &id).await?;
        Ok(session.snapshot())
    }

    pub(crate) async fn sign_out_profile(&self) -> Result<Snapshot> {
        let mut session = self.session.lock().await;
        session.clear_profile();
        Ok(session.snapshot())
    }

    pub(crate) async fn sign_out(&self) -> Result<Snapshot> {
        let mut session = self.session.lock().await;
        let store = self.store.clone();
        tokio::task::spawn_blocking(move || store.forget_remembered_profiles())
            .await
            .map_err(|_| storage_error())?
            .map_err(|_| storage_error())?;
        self.save_token(None).await?;
        *session = Session::default();
        Ok(session.snapshot())
    }
}

#[cfg(test)]
mod acceptance {
    use super::*;

    #[test]
    #[ignore = "uses a signed-in test installation to compare the live primary profile paths"]
    fn live_primary_profile() {
        tauri::async_runtime::block_on(async {
            let folder = std::path::PathBuf::from(
                std::env::var_os("PLEXFLIX_ACCEPTANCE_COPY")
                    .expect("configure isolated copy folder"),
            );
            let app = App::open(&folder).expect("open copied signed-in test state");
            let token = app
                .store
                .account_token()
                .expect("access protected test state")
                .expect("authorize the test app before copying");
            let init = app
                .refresh_session()
                .await
                .expect("validate signed-in test account");
            let primary = app.plex.account(&token).await.expect("verify account").uuid;
            assert!(
                init.profiles
                    .iter()
                    .any(|profile| profile.uuid == primary && !profile.pin_required),
                "a verified unprotected primary profile is required"
            );
            let account_resources = app.plex.servers(&token).await.map(|servers| servers.len());
            println!("Account credential resource result: {account_resources:?}");
            let switched = app.plex.switch_profile(&token, &primary, "").await;
            match switched {
                Ok(credential) => println!(
                    "Switched primary credential resource result: {:?}",
                    app.plex
                        .servers(&credential)
                        .await
                        .map(|servers| servers.len())
                ),
                Err(error) => println!("Primary switch response: {error:?}"),
            }
            let result = app
                .switch_profile(primary, String::new())
                .await
                .expect("select primary through application");
            assert!(result.active_profile.is_some());
            assert!(!result.servers.is_empty());
            println!("Primary profile selection succeeded with authorized PMS resources.");
        });
    }

    #[test]
    fn remembered_profile_opens_only_while_present_and_unprotected() {
        let profiles = [
            Profile {
                uuid: "primary".into(),
                title: "Primary".into(),
                pin_required: false,
            },
            Profile {
                uuid: "locked".into(),
                title: "Locked".into(),
                pin_required: true,
            },
        ];
        assert_eq!(
            auto_profile(Some("primary"), &profiles).as_deref(),
            Some("primary")
        );
        assert_eq!(auto_profile(Some("locked"), &profiles), None);
        assert_eq!(auto_profile(Some("removed"), &profiles), None);
        assert_eq!(auto_profile(None, &profiles), None);
    }

    #[test]
    fn elapsed_pin_deadline_ends_attempt_before_polling_plex() {
        tauri::async_runtime::block_on(async {
            let folder = std::env::temp_dir().join(format!("plexflix-expiry-{}", Uuid::new_v4()));
            let app = App::open(&folder).expect("open fixture");
            let id = Uuid::new_v4().to_string();
            let now = Instant::now();
            app.session.lock().await.pending = Some(Pending {
                id: id.clone(),
                pin: Pin {
                    id: 0,
                    code: "TEST".into(),
                    expires_in: 900,
                },
                expires: now,
                poll_after: now,
            });
            let result = app.poll_sign_in(id.clone()).await;
            assert!(matches!(result, Err(error) if error == plex_error(plex::Error::Expired)));
            assert!(app.session.lock().await.pending.is_none());
            assert!(
                matches!(app.poll_sign_in(id).await, Err(error) if error == "Sign-in attempt is no longer active.")
            );
            drop(app);
            std::fs::remove_file(folder.join("plexflix.db")).expect("remove fixture database");
            std::fs::remove_dir(folder).expect("remove empty fixture directory");
        });
    }

    #[test]
    #[ignore = "rotates the Plex JWT using an isolated copy of a signed-in test installation"]
    fn live_renewal_after_restart() {
        tauri::async_runtime::block_on(async {
            let folder = std::path::PathBuf::from(
                std::env::var_os("PLEXFLIX_ACCEPTANCE_COPY")
                    .expect("configure isolated copy folder"),
            );
            assert!(
                folder.join("plexflix.db").is_file(),
                "copy the closed test database first"
            );
            let expected_account = {
                let app = App::open(&folder).expect("open copied signed-in test state");
                let token = app
                    .store
                    .account_token()
                    .expect("access protected test state")
                    .expect("authorize the test app before copying");
                let account = app
                    .plex
                    .account(&token)
                    .await
                    .expect("verify signed-in test account");
                let rejected_fixture = "plexflix-acceptance-rejected-account-fixture";
                assert!(
                    matches!(
                        app.plex.account(rejected_fixture).await,
                        Err(plex::Error::Unauthorized)
                    ),
                    "the simulated invalid access credential must actually be rejected by Plex"
                );
                app.save_token(Some(Zeroizing::new(rejected_fixture.to_owned())))
                    .await
                    .expect("replace access credential in the isolated copy");
                account.uuid
            };
            {
                let app = App::open(&folder).expect("reopen copied state with rejected credential");
                let snapshot = app
                    .refresh_session()
                    .await
                    .expect("live Plex nonce renewal");
                assert!(snapshot.signed_in);
                assert!(!snapshot.profiles.is_empty());
                assert!(
                    app.session.lock().await.account.as_deref() == Some(expected_account.as_str()),
                    "renewed credential must belong to the same account"
                );
            }
            let app = App::open(&folder).expect("reopen copied state with renewed credential");
            let token = app
                .store
                .account_token()
                .expect("read renewed protected state")
                .expect("renewed credential persisted");
            assert!(
                app.plex
                    .account(&token)
                    .await
                    .expect("verify persisted renewed access")
                    .uuid
                    == expected_account
            );
            println!(
                "Plex rejected the fixture, renewed via the registered key on restart, and accepted persisted access for the same account."
            );
        });
    }

    #[test]
    #[ignore = "uses the configured PLEX_TOKEN to switch live unprotected profiles"]
    fn live_profile_switch_and_restart() {
        tauri::async_runtime::block_on(async {
            let token = Zeroizing::new(std::env::var("PLEX_TOKEN").expect("configure PLEX_TOKEN"));
            let folder =
                std::env::temp_dir().join(format!("plexflix-acceptance-{}", Uuid::new_v4()));
            let (first_profile, chosen_server, profile_count) = {
                let app = App::open(&folder).expect("open isolated app state");
                app.save_token(Some(token.clone()))
                    .await
                    .expect("seed protected account fixture");
                drop(app);
                let app = App::open(&folder).expect("reopen isolated app state");
                let initial = app.refresh_session().await.expect("restore seeded account");
                assert!(initial.signed_in);
                assert!(initial.active_profile.is_none());
                let unprotected: Vec<_> = initial
                    .profiles
                    .iter()
                    .filter(|profile| !profile.pin_required)
                    .collect();
                let mut selected = None;
                let mut switched = None;
                for profile in unprotected {
                    if let Ok(state) = app
                        .switch_profile(profile.uuid.clone(), String::new())
                        .await
                    {
                        assert_eq!(state.active_profile.as_deref(), Some(profile.uuid.as_str()));
                        assert!(state.active_server.is_none());
                        assert!(state.libraries.is_empty());
                        if let Some((first, server)) = selected {
                            assert_ne!(profile.uuid, first);
                            assert!(
                                app.store
                                    .preferred_server(
                                        app.session
                                            .lock()
                                            .await
                                            .account
                                            .as_deref()
                                            .expect("account"),
                                        &profile.uuid,
                                    )
                                    .expect("read second profile preference")
                                    .is_none()
                            );
                            switched = Some((first, server));
                            break;
                        }
                        for server in state.servers {
                            if let Ok(active) = app.select_server(server.id.clone()).await {
                                assert_eq!(
                                    active.active_server.as_deref(),
                                    Some(server.id.as_str())
                                );
                                selected = Some((profile.uuid.clone(), server.id));
                                break;
                            }
                        }
                    }
                }
                let (profile, server) = switched
                    .expect("two switchable unprotected profiles and one verified PMS required");
                assert!(
                    app.store
                        .account_token()
                        .expect("read protected account")
                        .is_some_and(|saved| *saved == *token)
                );
                (profile, server, initial.profiles.len())
            };
            {
                let restarted = App::open(&folder).expect("restart isolated app");
                let initial = restarted
                    .refresh_session()
                    .await
                    .expect("revalidate existing account");
                assert_eq!(initial.profiles.len(), profile_count);
                assert!(initial.active_profile.is_none());
                let state = restarted
                    .switch_profile(first_profile, String::new())
                    .await
                    .expect("reselect first profile");
                assert_eq!(state.active_server.as_deref(), Some(chosen_server.as_str()));
                println!(
                    "Live unprotected profile switching, unchanged protected account credential, and per-profile server restoration passed."
                );
            }
            std::fs::remove_file(folder.join("plexflix.db"))
                .expect("remove isolated test database");
            std::fs::remove_dir(folder).expect("remove empty test directory");
        });
    }
}
