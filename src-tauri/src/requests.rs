//! Requests (Seerr/Jellyseerr) and trending for the app session: connection,
//! Plex sign-in, Discover rows, title pages, requests and Plex Discover.
//!
//! The Seerr endpoint, its cleartext confirmation and each profile's session
//! cookie are kept across restarts with DPAPI (owner decision 2026-12-12).
//! A saved endpoint is checked by the same rules as a new one before use.
//! Each Seerr session belongs to the Plex profile that signed in; another
//! profile or server signs in again with its own credential.

use std::{future::Future, pin::Pin, sync::Arc, time::Instant};

use futures_util::future::{join, join_all, join3};
use reqwest::Url;
use serde::Serialize;
use zeroize::Zeroizing;

use super::{App, Failure, Result, failure, plex_failure, with_status};
use crate::{
    catalog::{self, Hub},
    matching::{CatalogIndex, MediaKind, Presence},
    seerr::{self, Assessment, Client, Detail, Quota, RequestState, Submitted, Title},
    storage::SavedSeerr,
};

/// How long an exact-match index of the Plex catalog is reused.
const IDENTITIES_FOR: std::time::Duration = std::time::Duration::from_secs(10 * 60);
/// Upper bound of catalog pages read for matching (200 items each).
const IDENTITY_PAGES: u64 = 150;
/// Entries of the request list shown on Discover; each needs a title lookup.
const REQUEST_ROW: u32 = 20;

/// Reads Plex Discover trending; replaced in tests, which must not reach Plex.
pub(super) type Promoted = Arc<
    dyn for<'a> Fn(
            &'a crate::plex::Plex,
            &'a str,
        ) -> Pin<
            Box<dyn Future<Output = std::result::Result<Vec<Hub>, crate::plex::Error>> + Send + 'a>,
        > + Send
        + Sync,
>;

fn plex_promoted<'a>(
    plex: &'a crate::plex::Plex,
    token: &'a str,
) -> Pin<Box<dyn Future<Output = std::result::Result<Vec<Hub>, crate::plex::Error>> + Send + 'a>> {
    Box::pin(catalog::discover_promoted(plex, token))
}

pub(super) fn promoted() -> Promoted {
    Arc::new(plex_promoted)
}

#[derive(Default)]
pub(super) struct SeerrState {
    endpoint: Option<Url>,
    /// The private HTTP endpoint confirmed after the cleartext warning.
    consent: Option<Url>,
    version: Option<String>,
    session: Option<SeerrSession>,
    /// The Plex account whose saved connection was read.
    restored: Option<String>,
}

struct SeerrSession {
    cookie: Arc<Zeroizing<String>>,
    user: seerr::User,
    generation: u64,
}

pub(super) struct Identities {
    generation: u64,
    read_at: Instant,
    index: Arc<CatalogIndex>,
}

#[derive(Clone)]
struct Call {
    client: Arc<Client>,
    cookie: Arc<Zeroizing<String>>,
    user: u64,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct SeerrSnapshot {
    endpoint: Option<String>,
    secure: bool,
    connected: bool,
    user: Option<String>,
    version: Option<String>,
}

#[derive(Serialize)]
pub(crate) struct TitleRow {
    items: Vec<Title>,
    #[serde(skip_serializing_if = "Option::is_none")]
    error: Option<Failure>,
}

impl From<Result<Vec<Title>>> for TitleRow {
    fn from(result: Result<Vec<Title>>) -> Self {
        match result {
            Ok(items) => Self { items, error: None },
            Err(error) => Self {
                items: Vec::new(),
                error: Some(error),
            },
        }
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Discover {
    trending: TitleRow,
    /// Where the trending titles came from: `seerr` or `plexDiscover`.
    trending_source: Option<&'static str>,
    popular: TitleRow,
    requests: TitleRow,
}

/// Trending titles for the Discover and Home heroes, with their source.
#[derive(Serialize)]
pub(crate) struct Trending {
    source: Option<&'static str>,
    #[serde(flatten)]
    row: TitleRow,
}

#[derive(Serialize)]
pub(crate) struct TitlePage {
    detail: Detail,
    similar: Vec<Title>,
    quota: Option<Quota>,
}

#[derive(Debug, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase", tag = "kind")]
pub(crate) enum Outcome {
    Created { state: RequestState },
    NothingToRequest,
}

/// Errors of requests to the configured Seerr endpoint.
pub(super) fn seerr_failure(error: seerr::Error) -> Failure {
    match error {
        seerr::Error::Invalid => failure("seerrInvalid"),
        seerr::Error::Confirm => failure("seerrConfirm"),
        seerr::Error::Policy => failure("seerrPolicy"),
        seerr::Error::Unreachable => failure("seerrUnreachable"),
        seerr::Error::Redirect => failure("seerrRedirect"),
        seerr::Error::Unauthorized => failure("seerrDeclined"),
        seerr::Error::Forbidden => failure("seerrForbidden"),
        seerr::Error::NotFound => failure("seerrMissing"),
        seerr::Error::Conflict => failure("seerrDuplicate"),
        seerr::Error::Malformed => failure("seerrMalformed"),
        seerr::Error::Status(status) => with_status(
            "seerrStatus",
            format!("Requests rejected the call (HTTP {status})."),
            status,
        ),
    }
}

/// Content language for Seerr: the app's own language.
fn content_language(value: &str) -> &'static str {
    if value == "de" { "de" } else { "en" }
}

/// A Plex Discover film or series as a Requests title, by its TMDB id.
/// Items without a TMDB id cannot be matched or requested and are left out.
fn discover_title(item: &catalog::Item) -> Option<Title> {
    let kind = MediaKind::from_plex(&item.kind)?;
    let id = crate::matching::tmdb_id(item)?;
    let image = |value: &Option<String>| {
        value
            .as_deref()
            .filter(|source| source.starts_with("https://"))
            .map(str::to_owned)
    };
    Some(Title {
        kind,
        media_type: match kind {
            MediaKind::Movie => "movie",
            MediaKind::Show => "tv",
        },
        id,
        title: item.title.clone(),
        year: item.year.map(|year| year.to_string()),
        overview: item.summary.clone().filter(|text| !text.is_empty()),
        poster: image(&item.thumb),
        backdrop: image(&item.art),
        availability: seerr::Availability::Untracked,
        request: None,
        presence: "unknown",
        library_key: None,
    })
}

/// Titles of the Plex Discover hubs in order, each once.
fn discover_titles(hubs: &[Hub]) -> Vec<Title> {
    let mut seen = std::collections::HashSet::new();
    hubs.iter()
        .flat_map(|hub| hub.items.iter())
        .filter_map(discover_title)
        .filter(|title| seen.insert((title.kind, title.id)))
        .collect()
}

fn place(titles: &mut [Title], index: &CatalogIndex) {
    for title in titles {
        let (presence, key) = presence(index, title.kind, title.id);
        title.presence = presence;
        title.library_key = key;
    }
}

fn presence(index: &CatalogIndex, kind: MediaKind, id: u64) -> (&'static str, Option<String>) {
    match index.lookup(kind, Some(id)) {
        Presence::InLibrary(key) => ("inLibrary", Some(key)),
        Presence::Absent => ("absent", None),
        Presence::Unknown => ("unknown", None),
    }
}

impl App {
    fn seerr_state(&self) -> std::sync::MutexGuard<'_, SeerrState> {
        self.seerr
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
    }

    /// The active Plex credential: the switched profile's, else the account's.
    fn plex_credential(&self) -> Result<(Zeroizing<String>, u64)> {
        let session = self.state();
        if session.active_profile.is_none() {
            return Err(failure("selectProfile"));
        }
        let token = session
            .profile_token
            .clone()
            .or_else(|| session.token.clone())
            .ok_or_else(|| failure("signedOut"))?;
        Ok((token, session.generation))
    }

    /// The Plex account and profile a Requests connection is saved for,
    /// read together with the generation it belongs to.
    fn seerr_owner(&self, generation: u64) -> Result<Option<(String, String)>> {
        let session = self.state();
        if session.generation != generation {
            return Err(failure("profileChanged"));
        }
        Ok(session.account.clone().zip(session.active_profile.clone()))
    }

    /// Reads the saved Requests endpoint of the signed-in Plex account once.
    /// A saved endpoint is assessed like a new one; a cleartext endpoint is
    /// used only with the confirmation saved for exactly that endpoint.
    async fn restore_seerr(&self) {
        let Some(account) = self.state().account.clone() else {
            return;
        };
        if self.seerr_state().restored.as_deref() == Some(account.as_str()) {
            return;
        }
        let _flow = self.seerr_flow.lock().await;
        if self.seerr_state().restored.as_deref() == Some(account.as_str()) {
            return;
        }
        let owner = account.clone();
        let saved = self
            .blocking(move |store| store.seerr_connection(&owner))
            .await
            .ok()
            .flatten();
        let endpoint = saved.and_then(|saved| {
            let parse = |endpoint: &str| Url::parse(endpoint).ok();
            match seerr::assess(&saved.endpoint) {
                Assessment::Secure { endpoint } if endpoint == saved.endpoint => {
                    Some((parse(&endpoint)?, None))
                }
                Assessment::PrivateHttp { endpoint, .. }
                    if saved.confirmed && endpoint == saved.endpoint =>
                {
                    let url = parse(&endpoint)?;
                    Some((url.clone(), Some(url)))
                }
                _ => None,
            }
        });
        if self.state().account.as_deref() != Some(account.as_str()) {
            return;
        }
        let (endpoint, consent) = endpoint.unzip();
        *self.seerr_state() = SeerrState {
            endpoint,
            consent: consent.flatten(),
            version: None,
            session: None,
            restored: Some(account),
        };
    }

    fn seerr_client(&self) -> Result<Arc<Client>> {
        let state = self.seerr_state();
        let endpoint = state
            .endpoint
            .as_ref()
            .ok_or_else(|| failure("seerrNotConfigured"))?;
        Client::new(endpoint, state.consent.as_ref(), self.resolve.clone())
            .map(Arc::new)
            .map_err(seerr_failure)
    }

    fn current_session(&self, generation: u64) -> Option<(Arc<Zeroizing<String>>, u64)> {
        self.seerr_state()
            .session
            .as_ref()
            .filter(|session| session.generation == generation)
            .map(|session| (session.cookie.clone(), session.user.id))
    }

    /// A Seerr session for this profile, signing in with Plex when needed.
    async fn seerr_call(&self, generation: u64) -> Result<Call> {
        let client = self.seerr_client()?;
        if let Some((cookie, user)) = self.current_session(generation) {
            return Ok(Call {
                client,
                cookie,
                user,
            });
        }
        let _flow = self.seerr_flow.lock().await;
        if let Some((cookie, user)) = self.current_session(generation) {
            return Ok(Call {
                client,
                cookie,
                user,
            });
        }
        let (token, current) = self.plex_credential()?;
        if current != generation {
            return Err(failure("profileChanged"));
        }
        let owner = self.seerr_owner(generation)?;
        let saved = match owner.clone() {
            Some((account, profile)) => self
                .blocking(move |store| store.seerr_session(&account, &profile))
                .await
                .ok()
                .flatten(),
            None => None,
        };
        let resumed = match saved {
            Some(cookie) => match client.me(&cookie).await {
                Ok(user) => Some((cookie, user)),
                // Seerr no longer accepts the saved session: sign in again.
                Err(seerr::Error::Unauthorized) => {
                    self.forget_saved_session(owner.clone()).await;
                    None
                }
                Err(error) => return Err(seerr_failure(error)),
            },
            None => None,
        };
        let (cookie, user) = match resumed {
            Some(resumed) => resumed,
            None => {
                let (cookie, user) = client.sign_in(&token).await.map_err(seerr_failure)?;
                if let Some((account, profile)) = owner.clone() {
                    let saved = cookie.clone();
                    // A session that cannot be saved still works until Plexflix closes.
                    let _ = self
                        .blocking(move |store| {
                            store.set_seerr_session(&account, &profile, Some(saved.as_str()))
                        })
                        .await;
                }
                (cookie, user)
            }
        };
        if self.state().generation != generation {
            return Err(failure("profileChanged"));
        }
        let cookie = Arc::new(cookie);
        let mut state = self.seerr_state();
        // The endpoint was replaced or forgotten while signing in.
        if state.endpoint.as_ref() != Some(client.endpoint()) {
            return Err(failure("seerrNotConfigured"));
        }
        let id = user.id;
        state.session = Some(SeerrSession {
            cookie: cookie.clone(),
            user,
            generation,
        });
        Ok(Call {
            client,
            cookie,
            user: id,
        })
    }

    async fn forget_saved_session(&self, owner: Option<(String, String)>) {
        if let Some((account, profile)) = owner {
            let _ = self
                .blocking(move |store| store.set_seerr_session(&account, &profile, None))
                .await;
        }
    }

    fn drop_seerr_session(&self, generation: u64) {
        let mut state = self.seerr_state();
        if state
            .session
            .as_ref()
            .is_some_and(|session| session.generation == generation)
        {
            state.session = None;
        }
    }

    /// Runs a Seerr call. An expired session signs in again once; results of
    /// a profile or server that is no longer active are discarded.
    async fn with_seerr<T, F, Fut>(&self, call: F) -> Result<T>
    where
        F: Fn(Call) -> Fut,
        Fut: Future<Output = seerr::Result<T>>,
    {
        self.restore_seerr().await;
        let generation = self.state().generation;
        let result = match call(self.seerr_call(generation).await?).await {
            Err(seerr::Error::Unauthorized) => {
                self.drop_seerr_session(generation);
                if let Ok(owner) = self.seerr_owner(generation) {
                    self.forget_saved_session(owner).await;
                }
                call(self.seerr_call(generation).await?).await
            }
            result => result,
        };
        if self.state().generation != generation {
            return Err(failure("profileChanged"));
        }
        result.map_err(seerr_failure)
    }

    pub(crate) fn seerr_snapshot(&self) -> SeerrSnapshot {
        let generation = self.state().generation;
        let state = self.seerr_state();
        let session = state
            .session
            .as_ref()
            .filter(|session| session.generation == generation);
        SeerrSnapshot {
            endpoint: state.endpoint.as_ref().map(|url| url.as_str().to_owned()),
            secure: state
                .endpoint
                .as_ref()
                .is_some_and(|url| url.scheme() == "https"),
            connected: session.is_some(),
            user: session.map(|session| session.user.name.clone()),
            version: state.version.clone(),
        }
    }

    /// The Requests state for the settings page. A saved connection is read
    /// and its session resumed, so the page shows whether it still works.
    pub(crate) async fn seerr_status(&self) -> SeerrSnapshot {
        self.restore_seerr().await;
        if let Ok(client) = self.seerr_client() {
            let generation = self.state().generation;
            let version = client.status().await;
            let _ = self.seerr_call(generation).await;
            if let Ok(version) = version {
                let mut state = self.seerr_state();
                if state.endpoint.as_ref() == Some(client.endpoint()) {
                    state.version = Some(version);
                }
            }
        }
        self.seerr_snapshot()
    }

    /// Tests the endpoint without credentials, signs in with Plex and checks
    /// the session. The endpoint is kept, and saved for the Plex account, only
    /// when all three succeed. Private HTTP needs `confirm` for this exact
    /// endpoint; the confirmation is saved with it and holds only for it.
    pub(crate) async fn seerr_connect(
        &self,
        address: String,
        confirm: bool,
    ) -> Result<SeerrSnapshot> {
        let parse = |endpoint: String| Url::parse(&endpoint).map_err(|_| failure("seerrInvalid"));
        let (endpoint, consent) = match seerr::assess(&address) {
            Assessment::Secure { endpoint } => (parse(endpoint)?, None),
            Assessment::PrivateHttp { endpoint, .. } if confirm => {
                let endpoint = parse(endpoint)?;
                (endpoint.clone(), Some(endpoint))
            }
            Assessment::PrivateHttp { .. } => return Err(failure("seerrConfirm")),
            Assessment::Rejected { .. } => return Err(failure("seerrInvalid")),
        };
        let client = Client::new(&endpoint, consent.as_ref(), self.resolve.clone())
            .map_err(seerr_failure)?;
        let version = client.status().await.map_err(seerr_failure)?;
        let _flow = self.seerr_flow.lock().await;
        let (token, generation) = self.plex_credential()?;
        let (cookie, _) = client.sign_in(&token).await.map_err(seerr_failure)?;
        // The session counts only once Seerr accepts its cookie.
        let user = client.me(&cookie).await.map_err(seerr_failure)?;
        if self.state().generation != generation {
            return Err(failure("profileChanged"));
        }
        let owner = self.seerr_owner(generation)?;
        if let Some((account, profile)) = owner.clone() {
            let saved = SavedSeerr {
                endpoint: client.endpoint().as_str().to_owned(),
                confirmed: consent.is_some(),
            };
            let session = cookie.clone();
            self.blocking(move |store| {
                store.set_seerr_connection(&account, Some(&saved))?;
                store.set_seerr_session(&account, &profile, Some(session.as_str()))
            })
            .await?;
        }
        if self.state().generation != generation {
            return Err(failure("profileChanged"));
        }
        *self.seerr_state() = SeerrState {
            endpoint: Some(client.endpoint().clone()),
            consent: consent.map(|_| client.endpoint().clone()),
            version: Some(version),
            session: Some(SeerrSession {
                cookie: Arc::new(cookie),
                user,
                generation,
            }),
            restored: owner.map(|(account, _)| account),
        };
        Ok(self.seerr_snapshot())
    }

    /// Ends the Seerr session and forgets the endpoint, its confirmation and
    /// the saved sessions of the Plex account, on this PC as well.
    pub(crate) async fn seerr_disconnect(&self) -> Result<SeerrSnapshot> {
        self.restore_seerr().await;
        let _flow = self.seerr_flow.lock().await;
        let client = self.seerr_client().ok();
        let generation = self.state().generation;
        let owner = self.seerr_owner(generation)?;
        let saved = match owner.clone() {
            Some((account, profile)) => self
                .blocking(move |store| store.seerr_session(&account, &profile))
                .await
                .ok()
                .flatten(),
            None => None,
        };
        if let Some((account, _)) = owner.clone() {
            self.blocking(move |store| store.set_seerr_connection(&account, None))
                .await?;
        }
        let state = std::mem::replace(
            &mut *self.seerr_state(),
            SeerrState {
                restored: owner.map(|(account, _)| account),
                ..SeerrState::default()
            },
        );
        let cookie = state
            .session
            .map(|session| session.cookie)
            .or_else(|| saved.map(Arc::new));
        if let (Some(client), Some(cookie)) = (client, cookie) {
            // Best effort: the endpoint is forgotten either way.
            let _ = client.sign_out(&cookie).await;
        }
        Ok(self.seerr_snapshot())
    }

    /// Forgets the Seerr connection, here and on this PC, when the Plex
    /// account signs out.
    pub(super) async fn forget_seerr(&self) -> Result<()> {
        *self.seerr_state() = SeerrState::default();
        self.blocking(|store| store.forget_seerr()).await
    }

    /// Exact-match index of the movie and series libraries (PF-13). Absence
    /// is confirmed only when every page of every library was read.
    async fn identities(&self) -> Arc<CatalogIndex> {
        let mut cache = self.identities.lock().await;
        let generation = self.state().generation;
        if let Some(cached) = cache.as_ref()
            && cached.generation == generation
            && cached.read_at.elapsed() < IDENTITIES_FOR
        {
            return cached.index.clone();
        }
        let sections: Vec<String> = self
            .state()
            .libraries
            .iter()
            .filter(|library| matches!(library.kind.as_str(), "movie" | "show"))
            .map(|library| library.id.clone())
            .collect();
        let mut items = Vec::new();
        let mut complete = self.state().connection.is_some();
        let mut pages = 0;
        'sections: for section in &sections {
            let mut start = 0;
            loop {
                pages += 1;
                if pages > IDENTITY_PAGES {
                    complete = false;
                    break 'sections;
                }
                let section = section.as_str();
                let page = match self
                    .with_server(move |connection| async move {
                        catalog::section_identities(&self.plex, &connection, section, start).await
                    })
                    .await
                {
                    Ok(page) => page,
                    Err(_) => {
                        complete = false;
                        break;
                    }
                };
                let read = page.items.len() as u64;
                items.extend(page.items);
                start += read;
                match page.total {
                    Some(total) if start >= total => break,
                    Some(_) if read == 0 => {
                        complete = false;
                        break;
                    }
                    None if read < 200 => break,
                    _ => {}
                }
            }
        }
        let index = Arc::new(CatalogIndex::new(&items, complete));
        if self.state().generation == generation {
            *cache = Some(Identities {
                generation,
                read_at: Instant::now(),
                index: index.clone(),
            });
        }
        index
    }

    /// The newest requests with their titles. Entries whose title cannot be
    /// read are left out; the row fails only when nothing could be read.
    async fn request_row(&self, language: &'static str) -> Result<Vec<Title>> {
        let requests = self
            .with_seerr(move |call| async move {
                call.client.requests(&call.cookie, REQUEST_ROW, 0).await
            })
            .await?;
        let mut seen = std::collections::HashSet::new();
        let requests: Vec<_> = requests
            .into_iter()
            .filter(|request| seen.insert((request.kind, request.tmdb_id)))
            .collect();
        let lookups = join_all(requests.iter().map(|request| {
            let (kind, id) = (request.kind, request.tmdb_id);
            self.with_seerr(move |call| async move {
                call.client.detail(&call.cookie, kind, id, language).await
            })
        }))
        .await;
        let mut first_error = None;
        let mut titles = Vec::new();
        for (request, lookup) in requests.iter().zip(lookups) {
            match lookup {
                Ok(detail) => {
                    let mut title = detail.title;
                    title.request = Some(request.state);
                    titles.push(title);
                }
                Err(error) => {
                    first_error.get_or_insert(error);
                }
            }
        }
        match first_error {
            Some(error) if titles.is_empty() => Err(error),
            _ => Ok(titles),
        }
    }

    /// Discover: Seerr trending, popular films and the newest requests. Each
    /// row fails on its own.
    pub(crate) async fn seerr_discover(&self, language: String) -> Result<Discover> {
        let language = content_language(&language);
        // Without a Requests connection only the trending row has a source.
        self.restore_seerr().await;
        let connected = self.seerr_client().is_ok();
        let not_connected = || async { Err(failure("seerrNotConfigured")) };
        let (((source, trending), popular, requests), index) = join(
            join3(
                self.trending_titles(language),
                async {
                    if connected {
                        self.with_seerr(move |call| async move {
                            call.client.popular_movies(&call.cookie, language).await
                        })
                        .await
                    } else {
                        not_connected().await
                    }
                },
                async {
                    if connected {
                        self.request_row(language).await
                    } else {
                        not_connected().await
                    }
                },
            ),
            self.identities(),
        )
        .await;
        let mut rows = [trending, popular, requests];
        for row in &rows {
            if let Err(error) = row
                && error.code == "profileChanged"
            {
                return Err(error.clone());
            }
        }
        for titles in rows.iter_mut().flatten() {
            place(titles, &index);
        }
        let [trending, popular, requests] = rows;
        Ok(Discover {
            trending: trending.into(),
            trending_source: source,
            popular: popular.into(),
            requests: requests.into(),
        })
    }

    /// A Requests title page with similar titles and the profile's quota.
    pub(crate) async fn seerr_title(
        &self,
        media_type: String,
        id: u64,
        language: String,
    ) -> Result<TitlePage> {
        let kind = MediaKind::from_seerr(&media_type).ok_or_else(|| failure("invalidRequest"))?;
        let language = content_language(&language);
        let ((detail, similar, quota), index) = join(
            join3(
                self.with_seerr(move |call| async move {
                    call.client.detail(&call.cookie, kind, id, language).await
                }),
                self.with_seerr(move |call| async move {
                    call.client.similar(&call.cookie, kind, id, language).await
                }),
                self.with_seerr(move |call| async move {
                    call.client.quota(&call.cookie, call.user, kind).await
                }),
            ),
            self.identities(),
        )
        .await;
        let mut detail = detail?;
        let (presence, key) = presence(&index, kind, id);
        detail.place(presence, key);
        let mut similar = similar.unwrap_or_default();
        place(&mut similar, &index);
        Ok(TitlePage {
            detail,
            similar,
            quota: quota.ok(),
        })
    }

    /// Sends a request. A connection lost while sending leaves it unclear
    /// whether Seerr received it; the caller reloads the title instead of
    /// sending again.
    pub(crate) async fn seerr_request(
        &self,
        media_type: String,
        id: u64,
        mut seasons: Vec<u32>,
    ) -> Result<Outcome> {
        let kind = MediaKind::from_seerr(&media_type).ok_or_else(|| failure("invalidRequest"))?;
        seasons.sort_unstable();
        seasons.dedup();
        if kind == MediaKind::Movie && !seasons.is_empty() {
            return Err(failure("invalidRequest"));
        }
        let seasons = &seasons;
        match self
            .with_seerr(move |call| async move {
                call.client.request(&call.cookie, kind, id, seasons).await
            })
            .await
        {
            Ok(Submitted::Created(state)) => Ok(Outcome::Created { state }),
            Ok(Submitted::NothingToRequest) => Ok(Outcome::NothingToRequest),
            Err(error) if error.code == "seerrUnreachable" => Err(failure("seerrRequestUnclear")),
            Err(error) => Err(error),
        }
    }

    /// Requests titles for a search (films and series only).
    pub(crate) async fn seerr_search(&self, query: String, language: String) -> Result<Vec<Title>> {
        let query = query.trim().to_owned();
        if query.is_empty() || query.chars().count() > 200 {
            return Ok(Vec::new());
        }
        self.restore_seerr().await;
        self.seerr_client()?;
        let language = content_language(&language);
        let query = &query;
        let (titles, index) = join(
            self.with_seerr(move |call| async move {
                call.client.search(&call.cookie, query, language).await
            }),
            self.identities(),
        )
        .await;
        let mut titles = titles?;
        place(&mut titles, &index);
        Ok(titles)
    }

    /// Plex Discover trending with the active Plex credential (PF-19).
    /// Plex Discover trending (`hubs/promoted`) as Requests titles.
    async fn plex_discover(&self) -> Result<Vec<Title>> {
        let (token, generation) = self.plex_credential()?;
        let hubs = (self.promoted)(&self.plex, &token)
            .await
            .map_err(plex_failure)?;
        if self.state().generation != generation {
            return Err(failure("profileChanged"));
        }
        Ok(discover_titles(&hubs))
    }

    /// Trending as the owner decided on 2026-12-12: Seerr first; Plex Discover
    /// when Requests is not connected, fails or has no trending titles. When
    /// both fail, the Seerr error is reported if Requests is connected.
    async fn trending_titles(
        &self,
        language: &'static str,
    ) -> (Option<&'static str>, Result<Vec<Title>>) {
        self.restore_seerr().await;
        let seerr = if self.seerr_client().is_ok() {
            Some(
                self.with_seerr(move |call| async move {
                    call.client.trending(&call.cookie, language).await
                })
                .await,
            )
        } else {
            None
        };
        match seerr {
            Some(Ok(items)) if !items.is_empty() => return (Some("seerr"), Ok(items)),
            Some(Err(error)) if error.code == "profileChanged" => return (None, Err(error)),
            _ => {}
        }
        match (self.plex_discover().await, seerr) {
            (Ok(items), _) if !items.is_empty() => (Some("plexDiscover"), Ok(items)),
            (Err(error), _) if error.code == "profileChanged" => (None, Err(error)),
            (_, Some(seerr)) => (Some("seerr"), seerr),
            (discover, None) => (Some("plexDiscover"), discover),
        }
    }

    /// Trending titles for the Home hero, matched to the Plex catalog.
    pub(crate) async fn trending(&self, language: String) -> Result<Trending> {
        let language = content_language(&language);
        let ((source, result), index) =
            join(self.trending_titles(language), self.identities()).await;
        let mut items = match result {
            Err(error) if error.code == "profileChanged" => return Err(error),
            other => other,
        };
        if let Ok(titles) = items.as_mut() {
            place(titles, &index);
        }
        Ok(Trending {
            source,
            row: items.into(),
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::seerr::testing::{reply, serve};

    fn fixture() -> (App, std::path::PathBuf) {
        let folder =
            std::env::temp_dir().join(format!("plexflix-requests-{}", uuid::Uuid::new_v4()));
        let mut app = App::open(&folder).expect("open fixture");
        app.promoted = Arc::new(discover_offline);
        {
            let mut session = app.state();
            session.token = Some(Zeroizing::new("account-credential".into()));
            session.active_profile = Some("primary".into());
        }
        (app, folder)
    }

    type Hubs<'a> = Pin<
        Box<dyn Future<Output = std::result::Result<Vec<Hub>, crate::plex::Error>> + Send + 'a>,
    >;

    fn discover_offline<'a>(_: &'a crate::plex::Plex, _: &'a str) -> Hubs<'a> {
        Box::pin(async { Err(crate::plex::Error::Unreachable) })
    }

    fn discover_hubs() -> Vec<Hub> {
        let item =
            |value: serde_json::Value| serde_json::from_value::<catalog::Item>(value).unwrap();
        vec![
            Hub {
                title: "Trending".into(),
                kind: "mixed".into(),
                identifier: "promoted".into(),
                items: vec![
                    item(serde_json::json!({
                        "ratingKey": "5d776b", "type": "movie", "title": "Dune", "year": 2021,
                        "summary": "Paul Atreides.", "thumb": "https://image.tmdb.org/t/p/w500/p.jpg",
                        "art": "/library/metadata/5d776b/art",
                        "Guid": [{"id": "imdb://tt1160419"}, {"id": "tmdb://438631"}]
                    })),
                    // No TMDB id: cannot be matched or requested.
                    item(
                        serde_json::json!({"ratingKey": "5d7", "type": "movie", "title": "Unknown"}),
                    ),
                    item(serde_json::json!({
                        "ratingKey": "5d8", "type": "show", "title": "Severance", "year": 2022,
                        "Guid": [{"id": "tmdb://95396"}]
                    })),
                ],
            },
            Hub {
                title: "Also".into(),
                kind: "mixed".into(),
                identifier: "other".into(),
                items: vec![item(serde_json::json!({
                    "ratingKey": "5d9", "type": "movie", "title": "Dune again",
                    "Guid": [{"id": "tmdb://438631"}]
                }))],
            },
        ]
    }

    fn discover_online<'a>(_: &'a crate::plex::Plex, _: &'a str) -> Hubs<'a> {
        Box::pin(async { Ok(discover_hubs()) })
    }

    #[test]
    fn plex_discover_titles_need_a_tmdb_id_and_appear_once() {
        let titles = discover_titles(&discover_hubs());
        let found: Vec<_> = titles
            .iter()
            .map(|title| (title.media_type, title.id, title.title.as_str()))
            .collect();
        assert_eq!(
            found,
            [("movie", 438631, "Dune"), ("tv", 95396, "Severance")]
        );
        assert_eq!(titles[0].year.as_deref(), Some("2021"));
        assert_eq!(
            titles[0].poster.as_deref(),
            Some("https://image.tmdb.org/t/p/w500/p.jpg")
        );
        // Paths of the Discover service are not PMS paths; only absolute https artwork is kept.
        assert_eq!(titles[0].backdrop, None);
        assert_eq!(
            (
                titles[0].availability,
                titles[0].request,
                titles[0].presence
            ),
            (seerr::Availability::Untracked, None, "unknown")
        );
    }

    #[test]
    fn trending_uses_seerr_first_and_plex_discover_as_fallback() {
        let [signed, me] = signed_in();
        let mock = serve(vec![
            reply("200 OK", &[], r#"{"version":"2.7.3"}"#),
            signed,
            me,
            reply("200 OK", &[], FOUND),
            reply("200 OK", &[], r#"{"page":1,"results":[]}"#),
            reply("500 Internal Server Error", &[], "{}"),
            reply("500 Internal Server Error", &[], "{}"),
        ]);
        let (mut app, folder) = fixture();
        tauri::async_runtime::block_on(async {
            // Without Requests, Plex Discover fills trending; offline, its own error shows.
            let offline = app.trending("de".into()).await.unwrap();
            assert_eq!(offline.source, Some("plexDiscover"));
            assert_eq!(
                offline.row.error.map(|error| error.code),
                Some("plexUnreachable")
            );
            app.promoted = Arc::new(discover_online);
            let discover = app.seerr_discover("de".into()).await.unwrap();
            assert_eq!(discover.trending_source, Some("plexDiscover"));
            assert_eq!(discover.trending.items.len(), 2);
            for row in [&discover.popular, &discover.requests] {
                assert_eq!(
                    row.error.as_ref().map(|error| error.code),
                    Some("seerrNotConfigured")
                );
            }

            app.seerr_connect(format!("http://{}", mock.address), true)
                .await
                .unwrap();
            let seerr = app.trending("de".into()).await.unwrap();
            assert_eq!((seerr.source, seerr.row.items[0].id), (Some("seerr"), 603));
            // Seerr has no trending titles, then fails: Plex Discover steps in.
            for _ in 0..2 {
                let fallback = app.trending("de".into()).await.unwrap();
                assert_eq!(
                    (fallback.source, fallback.row.items[0].id),
                    (Some("plexDiscover"), 438631)
                );
            }
            // Both fail: the Seerr error is reported while Requests is connected.
            app.promoted = Arc::new(discover_offline);
            let failed = app.trending("de".into()).await.unwrap();
            assert_eq!(failed.source, Some("seerr"));
            assert_eq!(
                failed.row.error.map(|error| error.code),
                Some("seerrStatus")
            );
        });
        remove(app, folder);
    }

    fn remove(app: App, folder: std::path::PathBuf) {
        drop(app);
        std::fs::remove_file(folder.join("plexflix.db")).expect("remove fixture database");
        std::fs::remove_dir(folder).expect("remove empty fixture directory");
    }

    fn signed_in() -> [String; 2] {
        [
            reply(
                "200 OK",
                &["Set-Cookie: connect.sid=first; Path=/; HttpOnly"],
                r#"{"id":7,"displayName":"Joe"}"#,
            ),
            reply("200 OK", &[], r#"{"id":7,"displayName":"Joe"}"#),
        ]
    }

    const FOUND: &str =
        r#"{"page":1,"results":[{"id":603,"mediaType":"movie","title":"The Matrix"}]}"#;

    #[test]
    fn unencrypted_endpoints_need_confirmation_before_anything_is_sent() {
        let mock = serve(vec![reply("200 OK", &[], r#"{"version":"1"}"#)]);
        let (app, folder) = fixture();
        tauri::async_runtime::block_on(async {
            let address = format!("http://{}", mock.address);
            let refused = app.seerr_connect(address, false).await;
            assert_eq!(refused.err().map(|error| error.code), Some("seerrConfirm"));
            let public = app.seerr_connect("http://8.8.8.8:5055".into(), true).await;
            assert_eq!(public.err().map(|error| error.code), Some("seerrInvalid"));
            assert!(!app.seerr_snapshot().connected);
        });
        assert!(mock.seen.lock().unwrap().is_empty());
        remove(app, folder);
    }

    #[test]
    fn connecting_signs_in_per_profile_and_renews_an_expired_session_once() {
        let [signed, me] = signed_in();
        let mock = serve(vec![
            reply("200 OK", &[], r#"{"version":"2.7.3"}"#),
            signed.clone(),
            me,
            reply("200 OK", &[], FOUND),
            // Another profile signs in with its own credential.
            signed.clone(),
            reply("401 Unauthorized", &[], r#"{"message":"expired"}"#),
            signed,
            reply("200 OK", &[], FOUND),
        ]);
        let (app, folder) = fixture();
        tauri::async_runtime::block_on(async {
            let snapshot = app
                .seerr_connect(format!("http://{}", mock.address), true)
                .await
                .unwrap();
            assert!(snapshot.connected);
            assert_eq!(snapshot.user.as_deref(), Some("Joe"));
            assert_eq!(snapshot.version.as_deref(), Some("2.7.3"));
            let found = app
                .seerr_search("matrix".into(), "de".into())
                .await
                .unwrap();
            assert_eq!((found[0].id, found[0].presence), (603, "unknown"));
            {
                let mut session = app.state();
                session.generation += 1;
                session.profile_token = Some(Zeroizing::new("profile-credential".into()));
            }
            assert!(!app.seerr_snapshot().connected);
            let found = app
                .seerr_search("matrix".into(), "de".into())
                .await
                .unwrap();
            assert_eq!(found.len(), 1);
            assert!(app.seerr_snapshot().connected);
        });
        let seen = mock.seen.lock().unwrap();
        let lines: Vec<&str> = seen
            .iter()
            .map(|request| request.lines().next().unwrap())
            .collect();
        assert_eq!(lines.len(), 8);
        assert!(lines[3].starts_with("GET /api/v1/search?query=matrix&page=1&language=de "));
        assert!(seen[1].ends_with(r#"{"authToken":"account-credential"}"#));
        assert!(seen[4].ends_with(r#"{"authToken":"profile-credential"}"#));
        assert!(lines[6].starts_with("POST /api/v1/auth/plex "));
        drop(seen);
        tauri::async_runtime::block_on(app.forget_seerr()).unwrap();
        assert_eq!(app.seerr_snapshot().endpoint, None);
        remove(app, folder);
    }

    #[test]
    fn a_lost_connection_while_requesting_is_reported_as_unclear() {
        let [signed, me] = signed_in();
        let mock = serve(vec![reply("200 OK", &[], r#"{"version":"1"}"#), signed, me]);
        let (app, folder) = fixture();
        tauri::async_runtime::block_on(async {
            app.seerr_connect(format!("http://{}", mock.address), true)
                .await
                .unwrap();
            // The server is gone now: the request cannot be confirmed.
            let outcome = app.seerr_request("movie".into(), 603, Vec::new()).await;
            assert_eq!(
                outcome.err().map(|error| error.code),
                Some("seerrRequestUnclear")
            );
            let invalid = app.seerr_request("movie".into(), 603, vec![1]).await;
            assert_eq!(
                invalid.err().map(|error| error.code),
                Some("invalidRequest")
            );
            let person = app.seerr_title("person".into(), 1, "en".into()).await;
            assert_eq!(person.err().map(|error| error.code), Some("invalidRequest"));
        });
        remove(app, folder);
    }

    /// The app as it starts again: the same database, the account signed in.
    fn reopen(folder: &std::path::Path) -> App {
        let mut app = App::open(folder).expect("reopen fixture");
        app.promoted = Arc::new(discover_offline);
        {
            let mut session = app.state();
            session.token = Some(Zeroizing::new("account-credential".into()));
            session.account = Some("account-a".into());
            session.active_profile = Some("primary".into());
        }
        app
    }

    fn first_lines(mock: &crate::seerr::testing::Mock) -> Vec<String> {
        mock.seen
            .lock()
            .unwrap()
            .iter()
            .map(|request| request.lines().next().unwrap().to_owned())
            .collect()
    }

    #[test]
    fn the_connection_and_session_survive_a_restart() {
        let [signed, me] = signed_in();
        let mock = serve(vec![
            reply("200 OK", &[], r#"{"version":"2.7.3"}"#),
            signed.clone(),
            me.clone(),
            // After the restart: status, the saved session is accepted, search.
            reply("200 OK", &[], r#"{"version":"2.7.3"}"#),
            me,
            reply("200 OK", &[], FOUND),
            // Next restart: Seerr declines the saved session; one new sign-in.
            reply("401 Unauthorized", &[], r#"{"message":"expired"}"#),
            signed,
            reply("200 OK", &[], FOUND),
            // Disconnect signs the session out.
            reply("204 No Content", &[], ""),
        ]);
        let (app, folder) = fixture();
        drop(app);
        let address = format!("http://{}", mock.address);
        let app = reopen(&folder);
        tauri::async_runtime::block_on(async {
            app.seerr_connect(address.clone(), true).await.unwrap();
        });
        drop(app);
        let bytes = std::fs::read(folder.join("plexflix.db")).unwrap();
        for secret in ["connect.sid=first", address.as_str()] {
            assert!(
                !bytes
                    .windows(secret.len())
                    .any(|window| window == secret.as_bytes()),
                "{secret} is stored unprotected"
            );
        }

        let app = reopen(&folder);
        tauri::async_runtime::block_on(async {
            let status = app.seerr_status().await;
            assert_eq!(
                status.endpoint.as_deref(),
                Some(format!("{address}/").as_str())
            );
            assert!(status.connected);
            assert_eq!(status.user.as_deref(), Some("Joe"));
            assert_eq!(status.version.as_deref(), Some("2.7.3"));
            let found = app
                .seerr_search("matrix".into(), "de".into())
                .await
                .unwrap();
            assert_eq!(found[0].id, 603);
        });
        drop(app);

        let app = reopen(&folder);
        tauri::async_runtime::block_on(async {
            let found = app
                .seerr_search("matrix".into(), "de".into())
                .await
                .unwrap();
            assert_eq!(found[0].id, 603);
            assert!(app.seerr_snapshot().connected);
        });
        drop(app);

        let app = reopen(&folder);
        tauri::async_runtime::block_on(async {
            let gone = app.seerr_disconnect().await.unwrap();
            assert_eq!(gone.endpoint, None);
        });
        drop(app);
        let app = reopen(&folder);
        tauri::async_runtime::block_on(async {
            assert_eq!(app.seerr_status().await.endpoint, None);
        });

        let lines = first_lines(&mock);
        let seen = mock.seen.lock().unwrap();
        assert_eq!(lines.len(), 10);
        assert!(lines[4].starts_with("GET /api/v1/auth/me "));
        assert!(seen[4].contains("connect.sid=first"));
        assert!(lines[5].starts_with("GET /api/v1/search?"));
        assert!(lines[6].starts_with("GET /api/v1/auth/me "));
        assert!(lines[7].starts_with("POST /api/v1/auth/plex "));
        assert!(lines[9].starts_with("POST /api/v1/auth/logout "));
        drop(seen);
        remove(app, folder);
    }

    #[test]
    fn a_saved_endpoint_is_checked_like_a_new_one() {
        let (app, folder) = fixture();
        drop(app);
        let app = reopen(&folder);
        let save = |endpoint: &str, confirmed: bool| {
            app.store
                .set_seerr_connection(
                    "account-a",
                    Some(&SavedSeerr {
                        endpoint: endpoint.into(),
                        confirmed,
                    }),
                )
                .unwrap();
        };
        // Cleartext without the saved confirmation, and public cleartext, are not used.
        save("http://192.168.1.20:5055/", false);
        tauri::async_runtime::block_on(async {
            assert_eq!(app.seerr_status().await.endpoint, None);
        });
        drop(app);
        let app = reopen(&folder);
        app.store
            .set_seerr_connection(
                "account-a",
                Some(&SavedSeerr {
                    endpoint: "http://8.8.8.8:5055/".into(),
                    confirmed: true,
                }),
            )
            .unwrap();
        tauri::async_runtime::block_on(async {
            assert_eq!(app.seerr_status().await.endpoint, None);
            let search = app.seerr_search("x".into(), "de".into()).await.err();
            assert_eq!(search.map(|error| error.code), Some("seerrNotConfigured"));
        });
        drop(app);
        // Another Plex account does not see this account's connection.
        let app = reopen(&folder);
        app.store
            .set_seerr_connection(
                "account-a",
                Some(&SavedSeerr {
                    endpoint: "https://requests.example.com/".into(),
                    confirmed: false,
                }),
            )
            .unwrap();
        app.state().account = Some("account-b".into());
        tauri::async_runtime::block_on(async {
            assert_eq!(
                app.seerr_discover("de".into())
                    .await
                    .unwrap()
                    .popular
                    .error
                    .map(|error| error.code),
                Some("seerrNotConfigured")
            );
        });
        app.state().account = Some("account-a".into());
        app.seerr_state().restored = None;
        // Read without any call to the endpoint: saved, not yet signed in.
        tauri::async_runtime::block_on(app.restore_seerr());
        let status = app.seerr_snapshot();
        assert_eq!(
            status.endpoint.as_deref(),
            Some("https://requests.example.com/")
        );
        assert!(!status.connected);
        remove(app, folder);
    }

    #[test]
    fn nothing_is_read_before_requests_are_connected() {
        let (app, folder) = fixture();
        tauri::async_runtime::block_on(async {
            let search = app.seerr_search("x".into(), "de".into()).await.err();
            assert_eq!(search.map(|error| error.code), Some("seerrNotConfigured"));
            assert!(
                app.seerr_search("  ".into(), "de".into())
                    .await
                    .unwrap()
                    .is_empty()
            );
        });
        remove(app, folder);
    }
}
