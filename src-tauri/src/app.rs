use std::{
    collections::{HashMap, VecDeque},
    future::Future,
    sync::{Arc, Mutex as StateLock, MutexGuard},
    time::{Duration, Instant},
};

use futures_util::future::{join, join_all, join3};
use serde::Serialize;
use tokio::sync::Mutex;
use uuid::Uuid;
use zeroize::Zeroizing;

#[path = "requests.rs"]
mod requests;
pub(crate) use requests::{Discover, Outcome, SeerrSnapshot, TitlePage, Trending};

use crate::{
    catalog::{self, Artwork, Browse, Choice, Hub, Item, Page},
    plex::{self, Connection, Library, Pin, Plex, Profile, Server, SignInMethod},
    seerr,
    storage::{self, Store},
};

/// Renew the account credential once it has less than this left (Plex issues
/// seven-day credentials).
const RENEW_BEFORE_SECONDS: u64 = 2 * 24 * 60 * 60;

/// Upper bound for decoded artwork kept in memory.
const ARTWORK_BUDGET: usize = 96 * 1024 * 1024;

pub(crate) struct App {
    plex: Plex,
    store: Arc<Store>,
    /// Session state. Held only for short, synchronous sections and never
    /// across a network call, so snapshots and catalog reads stay responsive.
    state: StateLock<Session>,
    /// Serializes sign-in, renewal, profile and server transitions.
    flow: Mutex<()>,
    /// Serializes route recovery so parallel catalog reads probe once.
    recovery: Mutex<()>,
    artwork: StateLock<ArtworkCache>,
    /// Requests connection; see `requests`.
    seerr: StateLock<requests::SeerrState>,
    /// Serializes Seerr sign-ins so parallel reads sign in once.
    seerr_flow: Mutex<()>,
    resolve: seerr::Resolve,
    /// Plex Discover trending; replaced in tests.
    promoted: requests::Promoted,
    identities: Mutex<Option<requests::Identities>>,
}

#[derive(Default)]
struct Session {
    token: Option<Zeroizing<String>>,
    account: Option<String>,
    profiles: Vec<Profile>,
    active_profile: Option<String>,
    /// Credential Plex issued for a switched profile. Kept in memory only.
    profile_token: Option<Zeroizing<String>>,
    servers: Vec<Server>,
    active_server: Option<String>,
    connection: Option<Connection>,
    reachable: bool,
    libraries: Vec<Library>,
    pending: Option<Pending>,
    /// Changes with every profile or server change. Results fetched for an
    /// older generation are discarded, so no response reaches another profile.
    generation: u64,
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
    server_reachable: bool,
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

/// An error the UI can show in either language: `code` selects the text,
/// `message` is the English fallback and `status` carries an HTTP status.
#[derive(Clone, Debug, PartialEq, Eq, Serialize)]
pub(crate) struct Failure {
    pub(crate) code: &'static str,
    pub(crate) message: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub(crate) status: Option<u16>,
}

pub(crate) type Result<T> = std::result::Result<T, Failure>;

pub(crate) fn failure(code: &'static str) -> Failure {
    let message = match code {
        "signedOut" => "Sign in to Plex first.",
        "alreadySignedIn" => "Sign out before connecting another Plex account.",
        "expired" => "The Plex session expired. Sign in again.",
        "attemptExpired" => "This sign-in attempt has expired.",
        "attemptInactive" => "Sign-in attempt is no longer active.",
        "browserUnavailable" => "Could not open the Plex authorization page.",
        "pinFormat" => "Enter the four-digit Plex Home PIN.",
        "profileUnavailable" => "Plex profile unavailable.",
        "selectProfile" => "Select a Plex profile first.",
        "profileReselect" => "Plex ended this profile's access. Choose the profile again.",
        "selectServer" => "Choose your Plex server first.",
        "serverUnavailable" => "Server is unavailable for this profile.",
        "profileChanged" => "The profile or server changed while this was loading.",
        "storage" => "Could not update protected local storage.",
        "invalidRequest" => "This request is not valid.",
        "plexDeclined" => "Plex declined the session. Sign in again if it has expired.",
        "plexDenied" => "Plex denied this action. Check the profile PIN or permissions.",
        "plexRateLimited" => "Plex is limiting requests. Try again shortly.",
        "plexUnreachable" => "Could not reach Plex. Check the internet connection and try again.",
        "plexInvalid" => "Plex returned an unexpected response.",
        "serverUnreachable" => {
            "Could not reach your Plex server. Check that it is running and connected."
        }
        "serverDeclined" => "Your Plex server declined access for this profile.",
        "serverMissing" => "This item is no longer on your Plex server.",
        "serverInvalid" => "Your Plex server returned an unexpected response.",
        "seerrNotConfigured" => "Connect Requests in Settings first.",
        "seerrInvalid" => "This Requests address cannot be used.",
        "seerrConfirm" => "Confirm the unencrypted connection to this exact address first.",
        "seerrPolicy" => {
            "The Requests address must lead only to your private network for an unencrypted connection."
        }
        "seerrUnreachable" => "Could not reach Requests. Check the address and that it is running.",
        "seerrRedirect" => "Requests redirected the connection. Enter the final address instead.",
        "seerrDeclined" => "Requests declined the Plex sign-in for this profile.",
        "seerrForbidden" => {
            "Requests does not allow this for your account, or your quota is used up."
        }
        "seerrMissing" => "Requests does not know this title.",
        "seerrDuplicate" => "This title has already been requested.",
        "seerrMalformed" => "Requests returned an unexpected response.",
        "seerrRequestUnclear" => {
            "The connection was lost while sending. Check the status before requesting again."
        }
        _ => "Something went wrong.",
    };
    Failure {
        code,
        message: message.into(),
        status: None,
    }
}

fn with_status(code: &'static str, message: String, status: u16) -> Failure {
    Failure {
        code,
        message,
        status: Some(status),
    }
}

/// Errors of plex.tv account and Home requests.
fn plex_failure(error: plex::Error) -> Failure {
    match error {
        plex::Error::Unauthorized => failure("plexDeclined"),
        plex::Error::Forbidden => failure("plexDenied"),
        plex::Error::Expired => failure("attemptExpired"),
        plex::Error::RateLimited => failure("plexRateLimited"),
        plex::Error::Unreachable => failure("plexUnreachable"),
        plex::Error::InvalidResponse => failure("plexInvalid"),
        plex::Error::Status(status) => with_status("plexStatus", error.message(), status),
    }
}

/// Errors of requests to the owner's PMS.
fn server_failure(error: plex::Error) -> Failure {
    match error {
        plex::Error::Unauthorized | plex::Error::Forbidden => failure("serverDeclined"),
        plex::Error::Unreachable => failure("serverUnreachable"),
        plex::Error::Status(404) => failure("serverMissing"),
        plex::Error::InvalidResponse | plex::Error::Expired => failure("serverInvalid"),
        plex::Error::RateLimited => failure("plexRateLimited"),
        plex::Error::Status(status) => with_status(
            "serverStatus",
            format!("Your Plex server rejected the request (HTTP {status})."),
            status,
        ),
    }
}

fn storage_failure() -> Failure {
    failure("storage")
}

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
            server_reachable: self.reachable,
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
        self.profile_token = None;
        self.servers.clear();
        self.active_server = None;
        self.connection = None;
        self.reachable = false;
        self.libraries.clear();
        self.generation += 1;
    }

    /// Back to signed out. The generation keeps counting so that responses
    /// of the old session are still recognized as stale.
    fn reset(&mut self) {
        let generation = self.generation + 1;
        *self = Session {
            generation,
            ..Session::default()
        };
    }
}

/// Artwork kept for the current profile and server only.
#[derive(Default)]
struct ArtworkCache {
    generation: u64,
    bytes: usize,
    order: VecDeque<String>,
    entries: HashMap<String, Arc<Artwork>>,
}

impl ArtworkCache {
    fn get(&mut self, generation: u64, key: &str) -> Option<Arc<Artwork>> {
        if self.generation != generation {
            *self = ArtworkCache {
                generation,
                ..ArtworkCache::default()
            };
        }
        self.entries.get(key).cloned()
    }

    fn put(&mut self, generation: u64, key: String, artwork: Arc<Artwork>) {
        let size = artwork.bytes.len();
        if self.generation != generation
            || size > ARTWORK_BUDGET / 8
            || self.entries.contains_key(&key)
        {
            return;
        }
        self.bytes += size;
        self.order.push_back(key.clone());
        self.entries.insert(key, artwork);
        while self.bytes > ARTWORK_BUDGET {
            let Some(oldest) = self.order.pop_front() else {
                break;
            };
            if let Some(removed) = self.entries.remove(&oldest) {
                self.bytes -= removed.bytes.len();
            }
        }
    }
}

/// Decodes `{width}x{height}{source}` from the artwork protocol path.
pub(crate) fn artwork_request(path: &str) -> Option<(u32, u32, String)> {
    let decoded = percent_decode(path.trim_start_matches('/'))?;
    let (width, rest) = decoded.split_once('x')?;
    let digits = rest.bytes().take_while(u8::is_ascii_digit).count();
    let (height, source) = rest.split_at(digits);
    let width: u32 = width.parse().ok()?;
    let height: u32 = height.parse().ok()?;
    catalog::artwork_source(source)?;
    Some((width, height, source.to_owned()))
}

fn percent_decode(value: &str) -> Option<String> {
    let bytes = value.as_bytes();
    let mut output = Vec::with_capacity(bytes.len());
    let mut index = 0;
    while index < bytes.len() {
        if bytes[index] == b'%' {
            let hex = std::str::from_utf8(bytes.get(index + 1..index + 3)?).ok()?;
            output.push(u8::from_str_radix(hex, 16).ok()?);
            index += 3;
        } else {
            output.push(bytes[index]);
            index += 1;
        }
    }
    String::from_utf8(output).ok()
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

fn renewal_due(token: &str, now: u64) -> bool {
    plex::credential_expiry(token).is_some_and(|expiry| expiry <= now + RENEW_BEFORE_SECONDS)
}

/// One Home row. A failed row carries its error so the others still show.
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Row {
    items: Vec<Item>,
    #[serde(skip_serializing_if = "Option::is_none")]
    error: Option<Failure>,
}

impl From<Result<Vec<Item>>> for Row {
    fn from(result: Result<Vec<Item>>) -> Self {
        match result {
            Ok(items) => Row { items, error: None },
            Err(error) => Row {
                items: Vec::new(),
                error: Some(error),
            },
        }
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Home {
    /// The title Home leads with. Until the trending sources of Stage 4 exist
    /// this is the local fallback: the latest started title, else the newest.
    hero: Option<Item>,
    continue_watching: Row,
    recently_added: Row,
    /// Recommendation hubs of the film and series libraries. They are
    /// supplementary; a failing library leaves Home usable.
    recommendations: Vec<Hub>,
}

/// Credits of a person in one library.
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Credits {
    library: String,
    title: String,
    items: Vec<Item>,
}

/// Picks the Home hero from local rows: an item with a backdrop, preferring
/// what the profile is watching, then what was added last.
fn local_hero(continue_watching: &[Item], recently_added: &[Item]) -> Option<Item> {
    continue_watching
        .iter()
        .chain(recently_added)
        .find(|item| item.art.is_some() && item.rating_key.is_some())
        .cloned()
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Filters {
    genres: Vec<Choice>,
    letters: Vec<Choice>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Details {
    item: Item,
    children: Vec<Item>,
    similar: Vec<Item>,
    extras: Vec<Item>,
    /// The episode to continue with, for a series or a season.
    next_up: Option<Item>,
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
            state: StateLock::new(session),
            flow: Mutex::new(()),
            recovery: Mutex::new(()),
            artwork: StateLock::new(ArtworkCache::default()),
            seerr: StateLock::new(requests::SeerrState::default()),
            seerr_flow: Mutex::new(()),
            resolve: seerr::system_resolver(),
            promoted: requests::promoted(),
            identities: Mutex::new(None),
        })
    }

    fn state(&self) -> MutexGuard<'_, Session> {
        self.state
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
    }

    fn artwork_cache(&self) -> MutexGuard<'_, ArtworkCache> {
        self.artwork
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
    }

    async fn blocking<T: Send + 'static>(
        &self,
        work: impl FnOnce(&Store) -> storage::Result<T> + Send + 'static,
    ) -> Result<T> {
        let store = self.store.clone();
        tokio::task::spawn_blocking(move || work(&store))
            .await
            .map_err(|_| storage_failure())?
            .map_err(|_| storage_failure())
    }

    async fn save_token(&self, token: Option<Zeroizing<String>>) -> Result<()> {
        self.blocking(move |store| store.set_account_token(token.as_deref().map(String::as_str)))
            .await
    }

    fn account_token(&self) -> Result<Zeroizing<String>> {
        self.state()
            .token
            .clone()
            .ok_or_else(|| failure("signedOut"))
    }

    /// Ends the session after Plex refused both the credential and its renewal.
    async fn expire(&self) -> Result<()> {
        self.save_token(None).await?;
        self.state().reset();
        Ok(())
    }

    /// Exchanges a fresh nonce signed with the device key for a new credential.
    /// A proactive renewal keeps the current credential when Plex declines.
    async fn renew(&self, proactive: bool) -> Result<Zeroizing<String>> {
        match self.plex.refresh().await {
            Ok(token) => {
                self.save_token(Some(token.clone())).await?;
                self.state().token = Some(token.clone());
                Ok(token)
            }
            Err(plex::Error::Unauthorized | plex::Error::Forbidden | plex::Error::Expired)
                if !proactive =>
            {
                self.expire().await?;
                Err(failure("expired"))
            }
            Err(error) => Err(plex_failure(error)),
        }
    }

    async fn renew_if_due(&self) -> Result<()> {
        let token = self.account_token()?;
        if renewal_due(&token, plex::now_seconds()) {
            // A failed early renewal is retried on the next validation; the
            // current credential stays usable until Plex rejects it.
            let _ = self.renew(true).await;
        }
        Ok(())
    }

    /// Runs a plex.tv request with the account credential and renews the
    /// credential once when Plex rejects it. Callers hold `flow`.
    async fn with_account<T, F, Fut>(&self, call: F) -> Result<T>
    where
        F: Fn(Zeroizing<String>) -> Fut,
        Fut: Future<Output = plex::Result<T>>,
    {
        let token = self.account_token()?;
        match call(token).await {
            Err(plex::Error::Unauthorized) => {
                let renewed = self.renew(false).await?;
                call(renewed).await.map_err(plex_failure)
            }
            result => result.map_err(plex_failure),
        }
    }

    /// Revalidates the account and its Home profiles. Callers hold `flow`.
    async fn refresh_identity(&self) -> Result<()> {
        self.renew_if_due().await?;
        let account = self
            .with_account(move |token| async move { self.plex.account(&token).await })
            .await?;
        let profiles = self
            .with_account(move |token| async move { self.plex.profiles(&token).await })
            .await?;
        let mut session = self.state();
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

    /// Reloads the profile's server list and server credentials. When Plex
    /// no longer accepts the switched profile credential, the profile closes
    /// and must be chosen again. Callers hold `flow`.
    async fn refresh_servers(&self) -> Result<()> {
        let (profile_token, generation) = {
            let session = self.state();
            if session.active_profile.is_none() {
                return Err(failure("selectProfile"));
            }
            (session.profile_token.clone(), session.generation)
        };
        let servers = match profile_token {
            Some(token) => match self.plex.servers(&token).await {
                Err(plex::Error::Unauthorized) => {
                    let mut session = self.state();
                    if session.generation == generation {
                        session.clear_profile();
                    }
                    return Err(failure("profileReselect"));
                }
                result => result.map_err(plex_failure)?,
            },
            None => {
                self.with_account(move |token| async move { self.plex.servers(&token).await })
                    .await?
            }
        };
        let mut session = self.state();
        if session.generation != generation {
            return Err(failure("profileChanged"));
        }
        if let Some(connection) = session.connection.as_mut()
            && let Some(fresh) = servers
                .iter()
                .find(|server| server.id == connection.server.id)
        {
            connection.server = connection.server.clone().with_credential_of(fresh);
        }
        session.servers = servers;
        Ok(())
    }

    /// Verifies a route to the server and loads its libraries. Callers hold `flow`.
    async fn connect_server(&self, id: &str) -> Result<()> {
        let mut renewed = false;
        loop {
            let (server, account, profile, generation) = {
                let session = self.state();
                let server = session
                    .servers
                    .iter()
                    .find(|server| server.id == id)
                    .cloned()
                    .ok_or_else(|| failure("serverUnavailable"))?;
                let account = session
                    .account
                    .clone()
                    .ok_or_else(|| failure("signedOut"))?;
                let profile = session
                    .active_profile
                    .clone()
                    .ok_or_else(|| failure("selectProfile"))?;
                (server, account, profile, session.generation)
            };
            let (connection, libraries) = match self.plex.connect(&server).await {
                Ok(found) => found,
                Err(plex::Error::Unauthorized) if !renewed => {
                    renewed = true;
                    self.refresh_servers().await?;
                    continue;
                }
                Err(error) => {
                    let mut session = self.state();
                    if session.generation == generation
                        && session.active_server.as_deref() == Some(id)
                    {
                        session.reachable = false;
                    }
                    return Err(server_failure(error));
                }
            };
            let server_id = id.to_owned();
            self.blocking(move |store| store.remember_server(&account, &profile, &server_id))
                .await?;
            let mut session = self.state();
            if session.generation != generation {
                return Err(failure("profileChanged"));
            }
            if session.active_server.as_deref() != Some(id) {
                session.generation += 1;
            }
            session.active_server = Some(id.to_owned());
            session.connection = Some(connection);
            session.reachable = true;
            session.libraries = libraries;
            return Ok(());
        }
    }

    /// Opens a Home profile. Callers hold `flow`.
    async fn select_profile(&self, id: &str, pin: &str) -> Result<()> {
        let (pin_required, account) = {
            let session = self.state();
            let profile = session
                .profiles
                .iter()
                .find(|profile| profile.uuid == id)
                .ok_or_else(|| failure("profileUnavailable"))?;
            let account = session
                .account
                .clone()
                .ok_or_else(|| failure("signedOut"))?;
            (profile.pin_required, account)
        };
        if pin_required && (pin.len() != 4 || !pin.bytes().all(|byte| byte.is_ascii_digit())) {
            return Err(failure("pinFormat"));
        }
        // Plex already authenticated this identity. Switching the unprotected
        // primary profile can return a credential Plex then rejects for resources.
        let profile_token = if id == account && !pin_required {
            None
        } else {
            Some(
                self.with_account(move |token| async move {
                    self.plex.switch_profile(&token, id, pin).await
                })
                .await?,
            )
        };
        let servers = match &profile_token {
            Some(token) => self.plex.servers(token).await.map_err(plex_failure)?,
            None => {
                self.with_account(move |token| async move { self.plex.servers(&token).await })
                    .await?
            }
        };
        let profile_id = id.to_owned();
        // Only an unprotected profile opens by itself on the next start; choosing
        // a protected profile forgets the remembered one so the picker appears.
        let preferred = self
            .blocking(move |store| {
                let remembered = (!pin_required).then_some(profile_id.as_str());
                store.set_remembered_profile(&account, remembered)?;
                store.preferred_server(&account, &profile_id)
            })
            .await?;
        {
            let mut session = self.state();
            session.clear_profile();
            session.active_profile = Some(id.to_owned());
            session.profile_token = profile_token;
            session.servers = servers;
        }
        let preferred = preferred.filter(|server| {
            self.state()
                .servers
                .iter()
                .any(|candidate| &candidate.id == server)
        });
        if let Some(server) = preferred {
            // Keep the new profile accessible when its last server is currently offline.
            let _ = self.connect_server(&server).await;
        }
        Ok(())
    }

    fn connection(&self) -> Result<(Connection, u64)> {
        let session = self.state();
        match &session.connection {
            Some(connection) => Ok((connection.clone(), session.generation)),
            None if session.active_profile.is_none() => Err(failure("selectProfile")),
            None => Err(failure("selectServer")),
        }
    }

    /// Probes the server's routes again after the current one stopped answering.
    async fn recover_route(&self, failed: &Connection, generation: u64) -> Result<Connection> {
        let _recovery = self.recovery.lock().await;
        {
            let session = self.state();
            if session.generation != generation {
                return Err(failure("profileChanged"));
            }
            if let Some(current) = &session.connection
                && current.root != failed.root
            {
                return Ok(current.clone());
            }
        }
        let probe = self.plex.connect(&failed.server).await;
        let mut session = self.state();
        if session.generation != generation {
            return Err(failure("profileChanged"));
        }
        match probe {
            Ok((connection, libraries)) => {
                session.connection = Some(connection.clone());
                session.libraries = libraries;
                session.reachable = true;
                Ok(connection)
            }
            Err(error) => {
                session.reachable = false;
                Err(server_failure(error))
            }
        }
    }

    /// Renews the server credential after the PMS declined it.
    async fn recover_credential(&self, generation: u64) -> Result<Connection> {
        let _flow = self.flow.lock().await;
        if self.state().generation != generation {
            return Err(failure("profileChanged"));
        }
        self.refresh_servers().await?;
        self.connection().map(|(connection, _)| connection)
    }

    /// Runs a PMS request on the verified route. An unreachable route is
    /// probed again and a declined server credential renewed, each once.
    /// Results of a profile or server that is no longer active are discarded.
    async fn with_server<T, F, Fut>(&self, call: F) -> Result<T>
    where
        F: Fn(Connection) -> Fut,
        Fut: Future<Output = plex::Result<T>>,
    {
        let (connection, generation) = self.connection()?;
        let result = match call(connection.clone()).await {
            Err(plex::Error::Unreachable) => {
                call(self.recover_route(&connection, generation).await?).await
            }
            Err(plex::Error::Unauthorized) => {
                call(self.recover_credential(generation).await?).await
            }
            result => result,
        };
        let mut session = self.state();
        if session.generation != generation {
            return Err(failure("profileChanged"));
        }
        match &result {
            Ok(_) => session.reachable = true,
            Err(plex::Error::Unreachable) => session.reachable = false,
            Err(_) => {}
        }
        result.map_err(server_failure)
    }

    pub(crate) async fn snapshot(&self) -> Result<Snapshot> {
        Ok(self.state().snapshot())
    }

    pub(crate) async fn begin_sign_in(&self, method: SignInMethod) -> Result<Attempt> {
        let _flow = self.flow.lock().await;
        {
            let mut session = self.state();
            if session.token.is_some() {
                return Err(failure("alreadySignedIn"));
            }
            session.pending = None;
        }
        let pin = self.plex.create_pin().await.map_err(plex_failure)?;
        let url = Plex::authorize_url(method, &pin.code);
        let (short_code, qr_url, browser_url) = match method {
            SignInMethod::Qr => (Some(pin.code.clone()), Some(url), None),
            SignInMethod::Browser => (Some(pin.code.clone()), None, Some(url)),
        };
        let id = Uuid::new_v4().to_string();
        let expires_in = pin.expires_in.min(900);
        let now = Instant::now();
        self.state().pending = Some(Pending {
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
        let _flow = self.flow.lock().await;
        let pin = {
            let mut session = self.state();
            let pending = session
                .pending
                .as_mut()
                .filter(|pending| pending.id == id)
                .ok_or_else(|| failure("attemptInactive"))?;
            let now = Instant::now();
            if now >= pending.expires {
                session.pending = None;
                return Err(failure("attemptExpired"));
            }
            if now < pending.poll_after {
                return Ok(None);
            }
            pending.poll_after = now + Duration::from_secs(3);
            Pin {
                id: pending.pin.id,
                code: pending.pin.code.clone(),
                expires_in: pending.pin.expires_in,
            }
        };
        let delay = match self.plex.poll(&pin).await {
            Ok(Some(token)) => {
                let (account, profiles) = self
                    .validate_new_credential(&token)
                    .await
                    .map_err(plex_failure)?;
                self.save_token(Some(token.clone())).await?;
                let mut session = self.state();
                session.reset();
                session.token = Some(token);
                session.account = Some(account.uuid);
                session.profiles = profiles;
                return Ok(Some(session.snapshot()));
            }
            Ok(None) => return Ok(None),
            Err(plex::Error::RateLimited) => 15,
            // A server-side failure while polling is transient, as before.
            Err(plex::Error::Unreachable | plex::Error::Status(500..)) => 6,
            Err(plex::Error::Expired) => {
                self.state().pending = None;
                return Err(failure("attemptExpired"));
            }
            Err(error) => return Err(plex_failure(error)),
        };
        if let Some(pending) = self
            .state()
            .pending
            .as_mut()
            .filter(|pending| pending.id == id)
        {
            pending.poll_after = Instant::now() + Duration::from_secs(delay);
        }
        Ok(None)
    }

    pub(crate) async fn cancel_sign_in(&self, id: String) -> Result<()> {
        let mut session = self.state();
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
        let _flow = self.flow.lock().await;
        self.refresh_identity().await?;
        Ok(self.state().snapshot())
    }

    pub(crate) async fn switch_profile(&self, id: String, pin: String) -> Result<Snapshot> {
        let pin = Zeroizing::new(pin);
        let _flow = self.flow.lock().await;
        self.select_profile(&id, &pin).await?;
        Ok(self.state().snapshot())
    }

    /// Startup path: revalidate the account, then open the remembered
    /// unprotected profile. Falls back to the profile picker if it cannot open.
    pub(crate) async fn resume_session(&self) -> Result<Snapshot> {
        let _flow = self.flow.lock().await;
        self.refresh_identity().await?;
        let (active, account, profiles) = {
            let session = self.state();
            (
                session.active_profile.is_some(),
                session.account.clone(),
                session.profiles.clone(),
            )
        };
        if !active && let Some(account) = account {
            let remembered = self
                .blocking(move |store| store.remembered_profile(&account))
                .await
                .ok()
                .flatten();
            if let Some(id) = auto_profile(remembered.as_deref(), &profiles) {
                let _ = self.select_profile(&id, "").await;
            }
        }
        Ok(self.state().snapshot())
    }

    /// After wake, a network change or a long idle period: renew the account
    /// credential when due, revalidate it, and verify the server route again.
    /// The session stays as it is while the network is not back yet.
    pub(crate) async fn revalidate(&self) -> Result<Snapshot> {
        let _flow = self.flow.lock().await;
        if self.state().token.is_none() {
            return Ok(self.state().snapshot());
        }
        self.refresh_identity().await?;
        let server = {
            let session = self.state();
            session
                .active_server
                .clone()
                .filter(|_| session.active_profile.is_some())
        };
        if let Some(server) = server {
            self.connect_server(&server).await?;
        }
        Ok(self.state().snapshot())
    }

    pub(crate) async fn select_server(&self, id: String) -> Result<Snapshot> {
        let _flow = self.flow.lock().await;
        self.connect_server(&id).await?;
        Ok(self.state().snapshot())
    }

    pub(crate) async fn sign_out_profile(&self) -> Result<Snapshot> {
        let _flow = self.flow.lock().await;
        let mut session = self.state();
        session.clear_profile();
        Ok(session.snapshot())
    }

    pub(crate) async fn sign_out(&self) -> Result<Snapshot> {
        let _flow = self.flow.lock().await;
        self.blocking(|store| store.forget_remembered_profiles())
            .await?;
        self.save_token(None).await?;
        self.forget_seerr().await?;
        let mut session = self.state();
        session.reset();
        Ok(session.snapshot())
    }

    // Catalog (Stage 2). These reads do not wait for `flow`.

    pub(crate) async fn home(&self) -> Result<Home> {
        let video_sections: Vec<String> = self
            .state()
            .libraries
            .iter()
            .filter(|library| matches!(library.kind.as_str(), "movie" | "show"))
            .map(|library| library.id.clone())
            .collect();
        let (continue_watching, recently_added, hubs) = join3(
            self.with_server(move |connection| async move {
                catalog::continue_watching(&self.plex, &connection).await
            }),
            self.with_server(move |connection| async move {
                catalog::recently_added(&self.plex, &connection)
                    .await
                    .map(catalog::group_recent)
            }),
            join_all(video_sections.iter().map(|section| {
                self.with_server(move |connection| async move {
                    catalog::section_hubs(&self.plex, &connection, section).await
                })
            })),
        )
        .await;
        for row in [&continue_watching, &recently_added] {
            if let Err(error) = row
                && matches!(
                    error.code,
                    "profileChanged" | "selectProfile" | "selectServer"
                )
            {
                return Err(error.clone());
            }
        }
        let recommendations = hubs
            .into_iter()
            .filter_map(Result::ok)
            .flatten()
            .filter(catalog::recommendation_hub)
            .take(8)
            .collect();
        let hero = local_hero(
            continue_watching.as_deref().unwrap_or_default(),
            recently_added.as_deref().unwrap_or_default(),
        );
        Ok(Home {
            hero,
            continue_watching: continue_watching.into(),
            recently_added: recently_added.into(),
            recommendations,
        })
    }

    /// A library's own home: the PMS hubs of that section.
    pub(crate) async fn library_hubs(&self, section: String) -> Result<Vec<Hub>> {
        let section = &section;
        self.with_server(move |connection| async move {
            catalog::section_hubs(&self.plex, &connection, section).await
        })
        .await
    }

    /// Titles a person appears in, per film and series library. A library
    /// that fails is left out as long as another one answered.
    pub(crate) async fn person(&self, id: String) -> Result<Vec<Credits>> {
        catalog::identifier(&id).map_err(|_| failure("invalidRequest"))?;
        let libraries: Vec<(String, String)> = self
            .state()
            .libraries
            .iter()
            .filter(|library| matches!(library.kind.as_str(), "movie" | "show"))
            .map(|library| (library.id.clone(), library.title.clone()))
            .collect();
        let id = &id;
        let results = join_all(libraries.iter().map(|(section, _)| {
            self.with_server(move |connection| async move {
                catalog::person_items(&self.plex, &connection, section, id).await
            })
        }))
        .await;
        let mut credits = Vec::new();
        let mut first_error = None;
        for ((section, title), result) in libraries.into_iter().zip(results) {
            match result {
                Ok(items) if !items.is_empty() => credits.push(Credits {
                    library: section,
                    title,
                    items,
                }),
                Ok(_) => {}
                Err(error) => {
                    first_error.get_or_insert(error);
                }
            }
        }
        match first_error {
            Some(error) if credits.is_empty() => Err(error),
            _ => Ok(credits),
        }
    }

    pub(crate) async fn library_items(
        &self,
        section: String,
        browse: Browse,
        start: u64,
        size: u64,
    ) -> Result<Page> {
        let (section, browse) = (&section, &browse);
        self.with_server(move |connection| async move {
            catalog::section_items(&self.plex, &connection, section, browse, start, size).await
        })
        .await
    }

    pub(crate) async fn library_collections(
        &self,
        section: String,
        start: u64,
        size: u64,
    ) -> Result<Page> {
        let section = &section;
        self.with_server(move |connection| async move {
            catalog::section_collections(&self.plex, &connection, section, start, size).await
        })
        .await
    }

    pub(crate) async fn library_filters(&self, section: String, browse: Browse) -> Result<Filters> {
        let (section, browse) = (&section, &browse);
        let (genres, letters) = join(
            self.with_server(move |connection| async move {
                catalog::section_genres(&self.plex, &connection, section).await
            }),
            self.with_server(move |connection| async move {
                catalog::section_letters(&self.plex, &connection, section, browse).await
            }),
        )
        .await;
        Ok(Filters {
            genres: genres?,
            letters: letters?,
        })
    }

    pub(crate) async fn collection_items(
        &self,
        key: String,
        start: u64,
        size: u64,
    ) -> Result<Page> {
        let key = &key;
        self.with_server(move |connection| async move {
            catalog::collection_items(&self.plex, &connection, key, start, size).await
        })
        .await
    }

    pub(crate) async fn details(&self, key: String) -> Result<Details> {
        let key = &key;
        let item = self
            .with_server(move |connection| async move {
                catalog::metadata(&self.plex, &connection, key).await
            })
            .await?;
        let children = if matches!(item.kind.as_str(), "show" | "season") {
            self.with_server(move |connection| async move {
                catalog::children(&self.plex, &connection, key).await
            })
            .await?
        } else {
            Vec::new()
        };
        // Related titles, extras and next-up are supplementary; their failure
        // leaves the details usable.
        let related = matches!(item.kind.as_str(), "movie" | "show");
        let (similar, extras, next_up) = join3(
            async {
                if !related {
                    return Vec::new();
                }
                self.with_server(move |connection| async move {
                    catalog::similar(&self.plex, &connection, key).await
                })
                .await
                .unwrap_or_default()
            },
            async {
                if !related {
                    return Vec::new();
                }
                self.with_server(move |connection| async move {
                    catalog::extras(&self.plex, &connection, key).await
                })
                .await
                .unwrap_or_default()
            },
            self.next_up(&item, &children),
        )
        .await;
        Ok(Details {
            item,
            children,
            similar,
            extras,
            next_up,
        })
    }

    async fn next_up(&self, item: &Item, children: &[Item]) -> Option<Item> {
        match item.kind.as_str() {
            "season" => catalog::next_episode(children).cloned(),
            "show" => {
                let season = catalog::next_season(children)?.rating_key.clone()?;
                let season = &season;
                let episodes = self
                    .with_server(move |connection| async move {
                        catalog::children(&self.plex, &connection, season).await
                    })
                    .await
                    .ok()?;
                catalog::next_episode(&episodes).cloned()
            }
            _ => None,
        }
    }

    pub(crate) async fn search(&self, query: String) -> Result<Vec<Hub>> {
        let query = &query;
        self.with_server(move |connection| async move {
            catalog::search(&self.plex, &connection, query).await
        })
        .await
    }

    pub(crate) async fn set_watched(&self, key: String, watched: bool) -> Result<()> {
        let key = &key;
        self.with_server(move |connection| async move {
            catalog::set_watched(&self.plex, &connection, key, watched).await
        })
        .await
    }

    pub(crate) async fn remove_from_continue_watching(&self, key: String) -> Result<()> {
        let key = &key;
        self.with_server(move |connection| async move {
            catalog::remove_from_continue_watching(&self.plex, &connection, key).await
        })
        .await
    }

    /// Artwork for the artwork protocol, cached per profile and server.
    pub(crate) async fn artwork(&self, path: &str) -> Result<Arc<Artwork>> {
        let (width, height, source) =
            artwork_request(path).ok_or_else(|| failure("invalidRequest"))?;
        let key = format!("{width}x{height}{source}");
        let generation = self.state().generation;
        if let Some(found) = self.artwork_cache().get(generation, &key) {
            return Ok(found);
        }
        let source = &source;
        let artwork = Arc::new(
            self.with_server(move |connection| async move {
                catalog::artwork(&self.plex, &connection, source, width, height).await
            })
            .await?,
        );
        self.artwork_cache().put(generation, key, artwork.clone());
        Ok(artwork)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn local_hero_prefers_started_titles_with_a_backdrop() {
        let item = |key: &str, art: bool| Item {
            rating_key: Some(key.into()),
            kind: "movie".into(),
            art: art.then(|| format!("/library/metadata/{key}/art/1")),
            ..Item::default()
        };
        let started = [item("1", false), item("2", true)];
        let added = [item("3", true)];
        assert_eq!(
            local_hero(&started, &added).and_then(|hero| hero.rating_key),
            Some("2".into())
        );
        assert_eq!(
            local_hero(&started[..1], &added).and_then(|hero| hero.rating_key),
            Some("3".into())
        );
        assert!(local_hero(&[], &[]).is_none());
    }

    fn fixture_app() -> (App, std::path::PathBuf) {
        let folder = std::env::temp_dir().join(format!("plexflix-core-{}", Uuid::new_v4()));
        (App::open(&folder).expect("open fixture"), folder)
    }

    fn remove(app: App, folder: std::path::PathBuf) {
        drop(app);
        std::fs::remove_file(folder.join("plexflix.db")).expect("remove fixture database");
        std::fs::remove_dir(folder).expect("remove empty fixture directory");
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
            let (app, folder) = fixture_app();
            let id = Uuid::new_v4().to_string();
            let now = Instant::now();
            app.state().pending = Some(Pending {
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
            assert_eq!(result.err().map(|error| error.code), Some("attemptExpired"));
            assert!(app.state().pending.is_none());
            assert_eq!(
                app.poll_sign_in(id).await.err().map(|error| error.code),
                Some("attemptInactive")
            );
            remove(app, folder);
        });
    }

    #[test]
    fn snapshot_does_not_wait_for_a_running_transition() {
        tauri::async_runtime::block_on(async {
            let (app, folder) = fixture_app();
            let flow = app.flow.lock().await;
            let snapshot = tokio::time::timeout(Duration::from_millis(200), app.snapshot())
                .await
                .expect("snapshot must not wait for the transition lock")
                .expect("snapshot");
            assert!(!snapshot.signed_in);
            drop(flow);
            remove(app, folder);
        });
    }

    #[test]
    fn catalog_reads_need_an_open_profile_and_server() {
        tauri::async_runtime::block_on(async {
            let (app, folder) = fixture_app();
            assert_eq!(
                app.search("x".into()).await.err().map(|error| error.code),
                Some("selectProfile")
            );
            app.state().active_profile = Some("primary".into());
            assert_eq!(
                app.home().await.err().map(|error| error.code),
                Some("selectServer")
            );
            remove(app, folder);
        });
    }

    #[test]
    fn results_of_a_replaced_profile_are_discarded() {
        tauri::async_runtime::block_on(async {
            let (app, folder) = fixture_app();
            let server = plex::fixture_servers().remove(0);
            {
                let mut session = app.state();
                session.active_profile = Some("primary".into());
                session.connection = Some(Connection {
                    root: server.urls_for_tests()[0].clone(),
                    server,
                });
            }
            let shared = &app;
            let result = shared
                .with_server(move |_| async move {
                    // The profile changes while the request is in flight.
                    shared.state().clear_profile();
                    Ok("old profile's data")
                })
                .await;
            assert_eq!(result.err().map(|error| error.code), Some("profileChanged"));
            remove(app, folder);
        });
    }

    #[test]
    fn sign_in_resets_old_session_state_and_advances_the_generation() {
        let mut session = Session {
            active_profile: Some("old".into()),
            generation: 4,
            reachable: true,
            ..Session::default()
        };
        session.reset();
        assert!(session.active_profile.is_none());
        assert!(!session.reachable);
        assert_eq!(session.generation, 5);
        session.clear_profile();
        assert_eq!(session.generation, 6);
    }

    #[test]
    fn renewal_is_due_two_days_before_expiry() {
        use base64::{Engine, engine::general_purpose::URL_SAFE_NO_PAD};
        let token = |expiry: u64| {
            format!(
                "e30.{}.c2ln",
                URL_SAFE_NO_PAD.encode(format!(r#"{{"exp":{expiry}}}"#))
            )
        };
        let now = 1_800_000_000;
        assert!(!renewal_due(&token(now + 7 * 86_400), now));
        assert!(renewal_due(&token(now + 86_400), now));
        assert!(renewal_due(&token(now - 1), now));
        assert!(!renewal_due("legacy-plex-token", now));
    }

    #[test]
    fn failures_carry_codes_for_both_languages() {
        assert_eq!(
            server_failure(plex::Error::Unreachable).code,
            "serverUnreachable"
        );
        assert_eq!(
            plex_failure(plex::Error::Unreachable).code,
            "plexUnreachable"
        );
        let status = server_failure(plex::Error::Status(503));
        assert_eq!((status.code, status.status), ("serverStatus", Some(503)));
        assert_eq!(
            serde_json::to_value(failure("expired")).unwrap(),
            serde_json::json!({"code": "expired", "message": "The Plex session expired. Sign in again."})
        );
    }

    #[test]
    fn artwork_requests_are_decoded_and_checked() {
        assert_eq!(
            artwork_request("/320x480%2Flibrary%2Fmetadata%2F101%2Fthumb%2F17"),
            Some((320, 480, "/library/metadata/101/thumb/17".into()))
        );
        assert_eq!(
            artwork_request("/96x96https%3A%2F%2Fmetadata-static.plex.tv%2Fpeople%2F1.jpg"),
            Some((
                96,
                96,
                "https://metadata-static.plex.tv/people/1.jpg".into()
            ))
        );
        assert_eq!(artwork_request("/320x480%2F%2Fevil.example%2Fa.jpg"), None);
        assert_eq!(artwork_request("/x480%2Fa"), None);
        assert_eq!(artwork_request("/320x480%ZZ"), None);
    }

    #[test]
    fn artwork_cache_is_bounded_and_scoped_to_the_generation() {
        let mut cache = ArtworkCache::default();
        let art = |size| {
            Arc::new(Artwork {
                bytes: vec![0; size],
                content_type: "image/jpeg".into(),
            })
        };
        cache.put(0, "a".into(), art(10));
        assert!(cache.get(0, "a").is_some());
        assert!(
            cache.get(1, "a").is_none(),
            "another profile sees no artwork"
        );
        cache.put(0, "stale".into(), art(10));
        assert!(cache.get(1, "stale").is_none());
        for index in 0..20 {
            cache.put(1, format!("big{index}"), art(ARTWORK_BUDGET / 9));
        }
        assert!(cache.bytes <= ARTWORK_BUDGET);
        assert!(cache.get(1, "big0").is_none());
        assert!(cache.get(1, "big19").is_some());
    }
}

#[cfg(test)]
mod acceptance {
    //! Live checks against the owner's Plex account. Run on the Windows PC only;
    //! see docs/stage-1-acceptance.md.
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
                    app.state().account.as_deref() == Some(expected_account.as_str()),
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
                                        app.state().account.as_deref().expect("account"),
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
