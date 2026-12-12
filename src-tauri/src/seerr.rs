//! Seerr/Jellyseerr client: endpoint policy (ADR-006), transport, Plex
//! sign-in and the discovery and request APIs (PF-12 to PF-14, PF-19).
//!
//! Field names, status values and response codes follow the published Seerr
//! API description and, where that description is incomplete (season status,
//! request type, failed and completed requests, the error codes of a new
//! request), the Seerr server source. Unknown values stay unknown.

use std::{
    future::Future,
    io,
    net::{IpAddr, SocketAddr},
    pin::Pin,
    sync::Arc,
    time::Duration,
};

use reqwest::{Client as Http, Method, Response, StatusCode, Url, header, redirect};
use serde::{Deserialize, Serialize, de::DeserializeOwned};
use serde_json::json;
use zeroize::Zeroizing;

use crate::matching::MediaKind;

/// How an entered Seerr address may be used.
#[derive(Debug, PartialEq, Serialize)]
#[serde(rename_all = "camelCase", tag = "kind")]
pub(crate) enum Assessment {
    /// HTTPS with certificate validation.
    Secure { endpoint: String },
    /// HTTP on a private network: only after a warning and confirmation of
    /// this exact endpoint, because the Plex credential is sent to it. A host
    /// name must resolve exclusively to private addresses when connecting.
    PrivateHttp { endpoint: String, resolves: bool },
    /// Not usable; `reason` selects the explanation.
    Rejected { reason: &'static str },
}

/// Checks an endpoint the owner entered. Nothing is resolved or contacted.
pub(crate) fn assess(input: &str) -> Assessment {
    let text = input.trim();
    let with_scheme = if text.contains("://") {
        text.to_owned()
    } else {
        format!("https://{text}")
    };
    let Ok(url) = Url::parse(&with_scheme) else {
        return Assessment::Rejected { reason: "invalid" };
    };
    if !url.username().is_empty()
        || url.password().is_some()
        || url.query().is_some()
        || url.fragment().is_some()
        || url.host_str().is_none_or(str::is_empty)
    {
        return Assessment::Rejected { reason: "invalid" };
    }
    let endpoint = normalize(url).as_str().to_owned();
    match endpoint.split_once("://").map(|(scheme, _)| scheme) {
        Some("https") => Assessment::Secure { endpoint },
        Some("http") => match literal_ip(&endpoint) {
            Some(ip) if private_address(ip) => Assessment::PrivateHttp {
                endpoint,
                resolves: false,
            },
            Some(_) => Assessment::Rejected {
                reason: "publicHttp",
            },
            None => Assessment::PrivateHttp {
                endpoint,
                resolves: true,
            },
        },
        _ => Assessment::Rejected { reason: "scheme" },
    }
}

/// The endpoint with a base path ending in `/`, so API paths join below it.
fn normalize(mut url: Url) -> Url {
    if !url.path().ends_with('/') {
        let path = format!("{}/", url.path());
        url.set_path(&path);
    }
    url
}

fn literal_ip(endpoint: &str) -> Option<IpAddr> {
    let url = Url::parse(endpoint).ok()?;
    url.host_str()?
        .trim_start_matches('[')
        .trim_end_matches(']')
        .parse()
        .ok()
}

fn private_address(ip: IpAddr) -> bool {
    match ip.to_canonical() {
        IpAddr::V4(ip) => ip.is_private() || ip.is_loopback(),
        IpAddr::V6(ip) => ip.is_unique_local() || ip.is_loopback(),
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Error {
    /// Malformed endpoint.
    Invalid,
    /// Private HTTP without confirmation of this exact endpoint.
    Confirm,
    /// DNS answered with a destination outside the private network, the port
    /// changed, or the connection did not reach the pinned address.
    Policy,
    Unreachable,
    Redirect,
    Unauthorized,
    Forbidden,
    NotFound,
    Conflict,
    Status(u16),
    /// The answer could not be read as the documented shape.
    Malformed,
}

pub(crate) type Result<T> = std::result::Result<T, Error>;

/// Resolves a host name. Replaceable so tests can change DNS answers.
pub(crate) type Resolve = Arc<
    dyn Fn(String, u16) -> Pin<Box<dyn Future<Output = io::Result<Vec<SocketAddr>>> + Send>>
        + Send
        + Sync,
>;

pub(crate) fn system_resolver() -> Resolve {
    Arc::new(|host, port| {
        Box::pin(async move {
            Ok(tokio::net::lookup_host((host.as_str(), port))
                .await?
                .collect())
        })
    })
}

fn pin_addresses(addresses: &[SocketAddr]) -> Result<SocketAddr> {
    if addresses.is_empty()
        || addresses
            .iter()
            .any(|address| !private_address(address.ip()))
    {
        return Err(Error::Policy);
    }
    Ok(addresses[0])
}

fn validate_endpoint(url: &Url, confirmed_endpoint: Option<&Url>) -> Result<()> {
    if !url.username().is_empty()
        || url.password().is_some()
        || url.query().is_some()
        || url.fragment().is_some()
        || url.host_str().is_none_or(str::is_empty)
    {
        return Err(Error::Invalid);
    }
    match url.scheme() {
        "https" => Ok(()),
        "http" if confirmed_endpoint == Some(url) => Ok(()),
        "http" => Err(Error::Confirm),
        _ => Err(Error::Invalid),
    }
}

fn check_response(status: StatusCode) -> Result<()> {
    match status {
        status if status.is_success() => Ok(()),
        status if status.is_redirection() => Err(Error::Redirect),
        StatusCode::UNAUTHORIZED => Err(Error::Unauthorized),
        StatusCode::FORBIDDEN => Err(Error::Forbidden),
        StatusCode::NOT_FOUND => Err(Error::NotFound),
        StatusCode::CONFLICT => Err(Error::Conflict),
        status => Err(Error::Status(status.as_u16())),
    }
}

fn builder() -> reqwest::ClientBuilder {
    Http::builder()
        .redirect(redirect::Policy::none())
        .connect_timeout(Duration::from_secs(4))
        .timeout(Duration::from_secs(15))
        .user_agent(concat!("Plexflix/", env!("CARGO_PKG_VERSION")))
}

/// The Seerr session cookie: the `name=value` parts of `Set-Cookie`.
fn session_cookie(headers: &header::HeaderMap) -> Option<Zeroizing<String>> {
    let parts: Vec<&str> = headers
        .get_all(header::SET_COOKIE)
        .iter()
        .filter_map(|value| value.to_str().ok())
        .filter_map(|value| value.split(';').next())
        .map(str::trim)
        .filter(|pair| {
            pair.split_once('=')
                .is_some_and(|(name, _)| !name.is_empty())
        })
        .collect();
    (!parts.is_empty()).then(|| Zeroizing::new(parts.join("; ")))
}

/// One configured Seerr endpoint. Every request goes below its base path, so
/// the session cookie and the Plex credential never reach another origin.
pub(crate) struct Client {
    endpoint: Url,
    https: Option<Http>,
    resolve: Resolve,
}

impl Client {
    /// `confirmed` is the private HTTP endpoint the owner confirmed after the
    /// cleartext warning; it must equal `endpoint` exactly.
    pub(crate) fn new(endpoint: &Url, confirmed: Option<&Url>, resolve: Resolve) -> Result<Self> {
        let endpoint = normalize(endpoint.clone());
        let confirmed = confirmed.map(|url| normalize(url.clone()));
        validate_endpoint(&endpoint, confirmed.as_ref())?;
        let https = match endpoint.scheme() {
            "https" => Some(
                builder()
                    .https_only(true)
                    .build()
                    .map_err(|_| Error::Unreachable)?,
            ),
            _ => None,
        };
        Ok(Self {
            endpoint,
            https,
            resolve,
        })
    }

    pub(crate) fn endpoint(&self) -> &Url {
        &self.endpoint
    }

    /// HTTPS uses the shared client with full certificate and host name
    /// validation. Private HTTP resolves again for every request, rejects the
    /// whole answer if any destination is not private, and dials only the
    /// pinned address, without a proxy and without keeping connections.
    async fn transport(&self) -> Result<(Http, Option<SocketAddr>)> {
        if let Some(http) = &self.https {
            return Ok((http.clone(), None));
        }
        let host = self.endpoint.host_str().ok_or(Error::Invalid)?;
        let port = self
            .endpoint
            .port_or_known_default()
            .ok_or(Error::Invalid)?;
        let literal = literal_ip(self.endpoint.as_str());
        let addresses = match literal {
            Some(ip) => vec![SocketAddr::new(ip, port)],
            None => (self.resolve)(host.to_owned(), port)
                .await
                .map_err(|_| Error::Unreachable)?,
        };
        if addresses.iter().any(|address| address.port() != port) {
            return Err(Error::Policy);
        }
        let pinned = pin_addresses(&addresses)?;
        let mut builder = builder().no_proxy().pool_max_idle_per_host(0).http1_only();
        if literal.is_none() {
            builder = builder.resolve(host, pinned);
        }
        Ok((
            builder.build().map_err(|_| Error::Unreachable)?,
            Some(pinned),
        ))
    }

    async fn send(
        &self,
        method: Method,
        path: &str,
        query: &[(&str, String)],
        cookie: Option<&str>,
        body: Option<Zeroizing<String>>,
    ) -> Result<Response> {
        let mut url = self.endpoint.join(path).map_err(|_| Error::Invalid)?;
        if !query.is_empty() {
            url.query_pairs_mut().extend_pairs(query);
        }
        let (http, pinned) = self.transport().await?;
        let mut request = http
            .request(method, url)
            .header(header::ACCEPT, "application/json");
        if let Some(cookie) = cookie {
            request = request.header(header::COOKIE, cookie);
        }
        if let Some(body) = body {
            request = request
                .header(header::CONTENT_TYPE, "application/json")
                .body(body.as_str().to_owned());
        }
        let response = request.send().await.map_err(|_| Error::Unreachable)?;
        if let Some(pinned) = pinned
            && response.remote_addr() != Some(pinned)
        {
            return Err(Error::Policy);
        }
        check_response(response.status())?;
        Ok(response)
    }

    async fn get<T: DeserializeOwned>(
        &self,
        path: &str,
        query: &[(&str, String)],
        cookie: &str,
    ) -> Result<T> {
        decode(
            self.send(Method::GET, path, query, Some(cookie), None)
                .await?,
        )
        .await
    }

    /// `GET /api/v1/status`, without credentials: the connection test.
    pub(crate) async fn status(&self) -> Result<String> {
        #[derive(Deserialize)]
        struct Status {
            version: String,
        }
        let status: Status = decode(
            self.send(Method::GET, "api/v1/status", &[], None, None)
                .await?,
        )
        .await?;
        Ok(status.version)
    }

    /// `POST /api/v1/auth/plex` with the active Plex credential. Returns the
    /// session cookie and the Seerr user.
    pub(crate) async fn sign_in(&self, plex_token: &str) -> Result<(Zeroizing<String>, User)> {
        let body = Zeroizing::new(json!({ "authToken": plex_token }).to_string());
        let response = self
            .send(Method::POST, "api/v1/auth/plex", &[], None, Some(body))
            .await?;
        let cookie = session_cookie(response.headers()).ok_or(Error::Malformed)?;
        let user: RawUser = decode(response).await?;
        Ok((cookie, user.into()))
    }

    pub(crate) async fn me(&self, cookie: &str) -> Result<User> {
        self.get::<RawUser>("api/v1/auth/me", &[], cookie)
            .await
            .map(User::from)
    }

    pub(crate) async fn sign_out(&self, cookie: &str) -> Result<()> {
        self.send(Method::POST, "api/v1/auth/logout", &[], Some(cookie), None)
            .await
            .map(drop)
    }

    /// `GET /api/v1/discover/trending`, films and series only.
    pub(crate) async fn trending(&self, cookie: &str, language: &str) -> Result<Vec<Title>> {
        let list: Results<RawTitle> = self
            .get(
                "api/v1/discover/trending",
                &[("page", "1".into()), ("language", language.into())],
                cookie,
            )
            .await?;
        Ok(titles(list.results, None))
    }

    /// `GET /api/v1/discover/movies`: popular films.
    pub(crate) async fn popular_movies(&self, cookie: &str, language: &str) -> Result<Vec<Title>> {
        let list: Results<RawTitle> = self
            .get(
                "api/v1/discover/movies",
                &[("page", "1".into()), ("language", language.into())],
                cookie,
            )
            .await?;
        Ok(titles(list.results, Some(MediaKind::Movie)))
    }

    /// `GET /api/v1/search`, films and series only.
    pub(crate) async fn search(
        &self,
        cookie: &str,
        query: &str,
        language: &str,
    ) -> Result<Vec<Title>> {
        let list: Results<RawTitle> = self
            .get(
                "api/v1/search",
                &[
                    ("query", query.into()),
                    ("page", "1".into()),
                    ("language", language.into()),
                ],
                cookie,
            )
            .await?;
        Ok(titles(list.results, None))
    }

    /// `GET /api/v1/request?take&skip&sort=added`, newest first. Requests
    /// carry no display data; callers look the titles up.
    pub(crate) async fn requests(
        &self,
        cookie: &str,
        take: u32,
        skip: u32,
    ) -> Result<Vec<Request>> {
        let list: RequestPage = self
            .get(
                "api/v1/request",
                &[
                    ("take", take.to_string()),
                    ("skip", skip.to_string()),
                    ("sort", "added".into()),
                ],
                cookie,
            )
            .await?;
        Ok(list
            .results
            .into_iter()
            .filter_map(Request::from_raw)
            .collect())
    }

    /// `GET /api/v1/movie/{id}` or `/tv/{id}`.
    pub(crate) async fn detail(
        &self,
        cookie: &str,
        kind: MediaKind,
        id: u64,
        language: &str,
    ) -> Result<Detail> {
        let raw: RawDetail = self
            .get(
                &format!("api/v1/{}/{id}", media_type(kind)),
                &[("language", language.into())],
                cookie,
            )
            .await?;
        Ok(Detail::from_raw(raw, kind))
    }

    /// `GET /api/v1/movie/{id}/similar` or `/tv/{id}/similar`.
    pub(crate) async fn similar(
        &self,
        cookie: &str,
        kind: MediaKind,
        id: u64,
        language: &str,
    ) -> Result<Vec<Title>> {
        let list: Results<RawTitle> = self
            .get(
                &format!("api/v1/{}/{id}/similar", media_type(kind)),
                &[("page", "1".into()), ("language", language.into())],
                cookie,
            )
            .await?;
        Ok(titles(list.results, Some(kind)))
    }

    /// `GET /api/v1/user/{id}/quota`.
    pub(crate) async fn quota(&self, cookie: &str, user: u64, kind: MediaKind) -> Result<Quota> {
        let raw: RawQuotas = self
            .get(&format!("api/v1/user/{user}/quota"), &[], cookie)
            .await?;
        let quota = match kind {
            MediaKind::Movie => raw.movie,
            MediaKind::Show => raw.tv,
        };
        quota.ok_or(Error::Malformed)
    }

    /// `POST /api/v1/request`. Films send only the TMDB id; series send the
    /// chosen seasons (0 is specials). 4K requests are not offered.
    pub(crate) async fn request(
        &self,
        cookie: &str,
        kind: MediaKind,
        id: u64,
        seasons: &[u32],
    ) -> Result<Submitted> {
        let mut body = json!({ "mediaType": media_type(kind), "mediaId": id, "is4k": false });
        if kind == MediaKind::Show {
            if seasons.is_empty() {
                return Err(Error::Invalid);
            }
            body["seasons"] = json!(seasons);
        }
        let response = self
            .send(
                Method::POST,
                "api/v1/request",
                &[],
                Some(cookie),
                Some(Zeroizing::new(body.to_string())),
            )
            .await?;
        // Seerr answers 202 when none of the seasons can be requested.
        if response.status() == StatusCode::ACCEPTED {
            return Ok(Submitted::NothingToRequest);
        }
        let created: RawRequest = decode(response).await?;
        Ok(Submitted::Created(RequestState::from_code(created.status)))
    }
}

async fn decode<T: DeserializeOwned>(response: Response) -> Result<T> {
    let bytes = response.bytes().await.map_err(|_| Error::Unreachable)?;
    serde_json::from_slice(&bytes).map_err(|_| Error::Malformed)
}

fn media_type(kind: MediaKind) -> &'static str {
    match kind {
        MediaKind::Movie => "movie",
        MediaKind::Show => "tv",
    }
}

/// TMDB artwork address for a path Seerr returned, such as `/abc.jpg`.
/// Anything that is not a plain image path is dropped.
fn tmdb_image(path: Option<String>, size: &str) -> Option<String> {
    let path = path?;
    let plain = path.starts_with('/')
        && path.len() <= 128
        && !path.contains("..")
        && path[1..]
            .bytes()
            .all(|byte| byte.is_ascii_alphanumeric() || matches!(byte, b'.' | b'_' | b'-'));
    plain.then(|| format!("https://image.tmdb.org/t/p/{size}{path}"))
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct User {
    pub id: u64,
    pub name: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawUser {
    id: u64,
    #[serde(default)]
    display_name: Option<String>,
    #[serde(default)]
    username: Option<String>,
    #[serde(default)]
    plex_username: Option<String>,
}

impl From<RawUser> for User {
    fn from(raw: RawUser) -> Self {
        let name = [raw.display_name, raw.username, raw.plex_username]
            .into_iter()
            .flatten()
            .find(|name| !name.trim().is_empty())
            .unwrap_or_default();
        Self { id: raw.id, name }
    }
}

/// Availability of a title or season on the media server, as Seerr tracks it.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) enum Availability {
    /// Seerr has no record of the title.
    Untracked,
    Unknown,
    Pending,
    Processing,
    Partial,
    Available,
    /// Value 6: blocklisted in Seerr, deleted in older Overseerr versions.
    Removed,
    Deleted,
}

impl Availability {
    fn from_code(code: Option<u8>) -> Self {
        match code {
            None => Self::Untracked,
            Some(2) => Self::Pending,
            Some(3) => Self::Processing,
            Some(4) => Self::Partial,
            Some(5) => Self::Available,
            Some(6) => Self::Removed,
            Some(7) => Self::Deleted,
            Some(_) => Self::Unknown,
        }
    }

    /// Whether a new request can make sense. Seerr decides finally.
    fn open(self) -> bool {
        matches!(
            self,
            Self::Untracked | Self::Unknown | Self::Removed | Self::Deleted
        )
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) enum RequestState {
    Pending,
    Approved,
    Declined,
    Failed,
    Completed,
    Unknown,
}

impl RequestState {
    fn from_code(code: Option<u8>) -> Self {
        match code {
            Some(1) => Self::Pending,
            Some(2) => Self::Approved,
            Some(3) => Self::Declined,
            Some(4) => Self::Failed,
            Some(5) => Self::Completed,
            _ => Self::Unknown,
        }
    }

    /// A request that still counts: waiting for approval or approved.
    fn active(self) -> bool {
        matches!(self, Self::Pending | Self::Approved)
    }
}

#[derive(Debug, PartialEq, Eq)]
pub(crate) enum Submitted {
    Created(RequestState),
    NothingToRequest,
}

/// A film or series from Seerr.
#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Title {
    #[serde(skip)]
    pub kind: MediaKind,
    pub media_type: &'static str,
    pub id: u64,
    pub title: String,
    pub year: Option<String>,
    pub overview: Option<String>,
    pub poster: Option<String>,
    pub backdrop: Option<String>,
    pub availability: Availability,
    /// The newest standard (not 4K) request, when Seerr lists one.
    pub request: Option<RequestState>,
    /// Exact match in the Plex catalog; set by the caller.
    pub presence: &'static str,
    pub library_key: Option<String>,
}

#[derive(Deserialize)]
struct Results<T> {
    #[serde(default = "Vec::new")]
    results: Vec<T>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawTitle {
    id: u64,
    #[serde(default)]
    media_type: Option<String>,
    #[serde(default)]
    title: Option<String>,
    #[serde(default)]
    name: Option<String>,
    #[serde(default)]
    overview: Option<String>,
    #[serde(default)]
    poster_path: Option<String>,
    #[serde(default)]
    backdrop_path: Option<String>,
    #[serde(default)]
    release_date: Option<String>,
    #[serde(default)]
    first_air_date: Option<String>,
    #[serde(default)]
    media_info: Option<RawMedia>,
}

#[derive(Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawMedia {
    #[serde(default)]
    tmdb_id: Option<u64>,
    #[serde(default)]
    media_type: Option<String>,
    #[serde(default)]
    status: Option<u8>,
    #[serde(default)]
    seasons: Vec<RawSeasonStatus>,
    #[serde(default)]
    requests: Vec<RawRequest>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawSeasonStatus {
    season_number: u32,
    #[serde(default)]
    status: Option<u8>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawRequest {
    #[serde(default)]
    id: u64,
    #[serde(default)]
    status: Option<u8>,
    #[serde(default, rename = "type")]
    kind: Option<String>,
    #[serde(default)]
    is4k: bool,
    #[serde(default)]
    seasons: Vec<RawSeasonStatus>,
    #[serde(default)]
    media: Option<Box<RawMedia>>,
}

#[derive(Deserialize)]
struct RequestPage {
    #[serde(default = "Vec::new")]
    results: Vec<RawRequest>,
}

fn kind_of(value: Option<&str>) -> Option<MediaKind> {
    value.and_then(MediaKind::from_seerr)
}

fn year(date: Option<&str>) -> Option<String> {
    let year = date?.get(..4)?;
    year.bytes()
        .all(|byte| byte.is_ascii_digit())
        .then(|| year.to_owned())
}

/// The newest standard request; Seerr lists them oldest first.
fn newest_request(requests: &[RawRequest]) -> Option<&RawRequest> {
    requests
        .iter()
        .filter(|request| !request.is4k)
        .max_by_key(|request| request.id)
}

fn title(raw: RawTitle, fallback: Option<MediaKind>) -> Option<Title> {
    let kind = kind_of(raw.media_type.as_deref()).or(fallback)?;
    if raw
        .media_type
        .as_deref()
        .is_some_and(|value| kind_of(Some(value)).is_none())
    {
        return None;
    }
    let name = match kind {
        MediaKind::Movie => raw.title.or(raw.name),
        MediaKind::Show => raw.name.or(raw.title),
    }
    .filter(|name| !name.trim().is_empty())?;
    let date = match kind {
        MediaKind::Movie => raw.release_date,
        MediaKind::Show => raw.first_air_date,
    };
    let media = raw.media_info.unwrap_or_default();
    let tracked = media.status.is_some() || !media.requests.is_empty();
    Some(Title {
        kind,
        media_type: media_type(kind),
        id: raw.id,
        title: name,
        year: year(date.as_deref()),
        overview: raw.overview.filter(|text| !text.trim().is_empty()),
        poster: tmdb_image(raw.poster_path, "w500"),
        backdrop: tmdb_image(raw.backdrop_path, "w1280"),
        availability: if tracked {
            Availability::from_code(media.status)
        } else {
            Availability::Untracked
        },
        request: newest_request(&media.requests)
            .map(|request| RequestState::from_code(request.status)),
        presence: "unknown",
        library_key: None,
    })
}

fn titles(results: Vec<RawTitle>, fallback: Option<MediaKind>) -> Vec<Title> {
    let mut seen = std::collections::HashSet::new();
    results
        .into_iter()
        .filter_map(|raw| title(raw, fallback))
        .filter(|title| seen.insert((title.kind, title.id)))
        .collect()
}

/// An entry of the request list: what was requested and its state.
#[derive(Debug, PartialEq, Eq)]
pub(crate) struct Request {
    pub kind: MediaKind,
    pub tmdb_id: u64,
    pub state: RequestState,
}

impl Request {
    fn from_raw(raw: RawRequest) -> Option<Self> {
        let media = raw.media.as_deref()?;
        let kind = kind_of(raw.kind.as_deref()).or(kind_of(media.media_type.as_deref()))?;
        Some(Self {
            kind,
            tmdb_id: media.tmdb_id.filter(|id| *id > 0)?,
            state: RequestState::from_code(raw.status),
        })
    }
}

#[derive(Clone, Debug, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Quota {
    #[serde(default)]
    pub days: Option<u32>,
    #[serde(default)]
    pub limit: Option<u32>,
    #[serde(default)]
    pub used: Option<u32>,
    #[serde(default)]
    pub remaining: Option<u32>,
    #[serde(default)]
    pub restricted: bool,
}

#[derive(Deserialize)]
struct RawQuotas {
    #[serde(default)]
    movie: Option<Quota>,
    #[serde(default)]
    tv: Option<Quota>,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct CastMember {
    pub name: String,
    pub character: Option<String>,
    pub photo: Option<String>,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Season {
    pub number: u32,
    pub name: String,
    pub episodes: Option<u32>,
    pub availability: Availability,
    pub request: Option<RequestState>,
    pub requestable: bool,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Detail {
    #[serde(flatten)]
    pub title: Title,
    pub tagline: Option<String>,
    pub genres: Vec<String>,
    pub runtime: Option<u32>,
    pub cast: Vec<CastMember>,
    pub seasons: Vec<Season>,
    /// A film can be requested, or a series has at least one open season.
    pub requestable: bool,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawDetail {
    #[serde(flatten)]
    title: RawTitle,
    #[serde(default)]
    tagline: Option<String>,
    #[serde(default)]
    genres: Vec<RawName>,
    #[serde(default)]
    runtime: Option<u32>,
    #[serde(default)]
    episode_run_time: Vec<u32>,
    #[serde(default)]
    credits: Option<RawCredits>,
    #[serde(default)]
    seasons: Vec<RawSeason>,
}

#[derive(Deserialize)]
struct RawName {
    #[serde(default)]
    name: String,
}

#[derive(Deserialize)]
struct RawCredits {
    #[serde(default)]
    cast: Vec<RawCast>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawCast {
    #[serde(default)]
    name: String,
    #[serde(default)]
    character: Option<String>,
    #[serde(default)]
    profile_path: Option<String>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawSeason {
    season_number: u32,
    #[serde(default)]
    name: Option<String>,
    #[serde(default)]
    episode_count: Option<u32>,
}

impl Detail {
    fn from_raw(mut raw: RawDetail, kind: MediaKind) -> Self {
        // Detail answers may omit the media type; the endpoint names it.
        raw.title.media_type = Some(media_type(kind).into());
        let media = raw.title.media_info.take().unwrap_or_default();
        let season_status: std::collections::HashMap<u32, Availability> = media
            .seasons
            .iter()
            .map(|season| (season.season_number, Availability::from_code(season.status)))
            .collect();
        let mut season_requests = std::collections::HashMap::new();
        let mut requests: Vec<&RawRequest> = media
            .requests
            .iter()
            .filter(|request| !request.is4k)
            .collect();
        requests.sort_by_key(|request| request.id);
        for request in requests {
            let state = RequestState::from_code(request.status);
            for season in &request.seasons {
                let season_state = match season.status {
                    Some(_) => RequestState::from_code(season.status),
                    None => state,
                };
                season_requests.insert(season.season_number, season_state);
            }
        }
        let tracked = media.status.is_some() || !media.requests.is_empty();
        let id = raw.title.id;
        let mut title = title(
            RawTitle {
                media_info: None,
                ..raw.title
            },
            Some(kind),
        )
        .unwrap_or_else(|| Title {
            kind,
            media_type: media_type(kind),
            id,
            title: String::new(),
            year: None,
            overview: None,
            poster: None,
            backdrop: None,
            availability: Availability::Untracked,
            request: None,
            presence: "unknown",
            library_key: None,
        });
        title.availability = if tracked {
            Availability::from_code(media.status)
        } else {
            Availability::Untracked
        };
        title.request =
            newest_request(&media.requests).map(|request| RequestState::from_code(request.status));
        let seasons: Vec<Season> = raw
            .seasons
            .into_iter()
            .map(|season| {
                let availability = season_status
                    .get(&season.season_number)
                    .copied()
                    .unwrap_or(Availability::Untracked);
                let request = season_requests.get(&season.season_number).copied();
                Season {
                    number: season.season_number,
                    name: season.name.unwrap_or_default(),
                    episodes: season.episode_count,
                    availability,
                    request,
                    requestable: availability.open() && !request.is_some_and(RequestState::active),
                }
            })
            .collect();
        let requestable = match kind {
            MediaKind::Movie => {
                title.availability.open() && !title.request.is_some_and(RequestState::active)
            }
            MediaKind::Show => seasons.iter().any(|season| season.requestable),
        };
        Self {
            title,
            tagline: raw.tagline.filter(|text| !text.trim().is_empty()),
            genres: raw
                .genres
                .into_iter()
                .map(|genre| genre.name)
                .filter(|name| !name.is_empty())
                .collect(),
            runtime: raw.runtime.or(raw.episode_run_time.first().copied()),
            cast: raw
                .credits
                .map(|credits| credits.cast)
                .unwrap_or_default()
                .into_iter()
                .filter(|member| !member.name.is_empty())
                .take(20)
                .map(|member| CastMember {
                    name: member.name,
                    character: member.character.filter(|text| !text.is_empty()),
                    photo: tmdb_image(member.profile_path, "w185"),
                })
                .collect(),
            seasons,
            requestable,
        }
    }

    /// Applies the exact Plex match: a film already in the library is opened
    /// there instead of requested (PF-13); series keep their open seasons.
    pub(crate) fn place(&mut self, presence: &'static str, key: Option<String>) {
        self.title.presence = presence;
        self.title.library_key = key;
        if self.title.kind == MediaKind::Movie && presence == "inLibrary" {
            self.requestable = false;
        }
    }
}

/// A local HTTP server for tests of this client and its callers.
#[cfg(test)]
pub(crate) mod testing {
    use super::Resolve;
    use std::{
        io::{Read, Write},
        net::{SocketAddr, TcpListener},
        sync::{Arc, Mutex},
    };

    /// A local HTTP server that answers each connection with the next scripted
    /// response and records the raw requests it received.
    pub(crate) struct Mock {
        pub(crate) address: SocketAddr,
        pub(crate) seen: Arc<Mutex<Vec<String>>>,
    }

    pub(crate) fn reply(status: &str, headers: &[&str], body: &str) -> String {
        let mut text = format!("HTTP/1.1 {status}\r\n");
        for header in headers {
            text.push_str(header);
            text.push_str("\r\n");
        }
        text.push_str(&format!(
            "Content-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
            body.len()
        ));
        text
    }

    pub(crate) fn serve(responses: Vec<String>) -> Mock {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let address = listener.local_addr().unwrap();
        let seen = Arc::new(Mutex::new(Vec::new()));
        let record = seen.clone();
        std::thread::spawn(move || {
            for response in responses {
                let Ok((mut stream, _)) = listener.accept() else {
                    return;
                };
                let mut data = Vec::new();
                let mut buffer = [0; 4096];
                loop {
                    let read = stream.read(&mut buffer).unwrap_or(0);
                    if read == 0 {
                        break;
                    }
                    data.extend_from_slice(&buffer[..read]);
                    let text = String::from_utf8_lossy(&data);
                    if let Some(end) = text.find("\r\n\r\n") {
                        let length = text[..end]
                            .lines()
                            .find_map(|line| {
                                line.to_ascii_lowercase()
                                    .strip_prefix("content-length:")
                                    .map(|value| value.trim().parse::<usize>().unwrap_or(0))
                            })
                            .unwrap_or(0);
                        if data.len() >= end + 4 + length {
                            break;
                        }
                    }
                }
                record
                    .lock()
                    .unwrap()
                    .push(String::from_utf8_lossy(&data).into_owned());
                let _ = stream.write_all(response.as_bytes());
            }
        });
        Mock { address, seen }
    }

    pub(crate) fn answers(sequence: Vec<Vec<SocketAddr>>) -> Resolve {
        let sequence = Arc::new(Mutex::new(sequence.into_iter()));
        Arc::new(move |_, _| {
            let next = sequence.lock().unwrap().next().unwrap_or_default();
            Box::pin(async move { Ok(next) })
        })
    }
}

#[cfg(test)]
mod tests {
    use super::testing::{answers, reply, serve};
    use super::*;

    fn confirmed(url: &str, resolve: Resolve) -> Client {
        let url = Url::parse(url).unwrap();
        Client::new(&url, Some(&url), resolve).unwrap()
    }

    fn run<T>(future: impl Future<Output = T>) -> T {
        tauri::async_runtime::block_on(future)
    }

    #[test]
    fn dns_failure_and_mixed_answers_fail_closed_regardless_of_order() {
        let private = "192.168.10.8:5055".parse().unwrap();
        let public = "[2606:4700:4700::1111]:5055".parse().unwrap();
        assert_eq!(pin_addresses(&[]), Err(Error::Policy));
        assert_eq!(pin_addresses(&[private, public]), Err(Error::Policy));
        assert_eq!(pin_addresses(&[public, private]), Err(Error::Policy));
        assert!(pin_addresses(&["[::ffff:8.8.8.8]:5055".parse().unwrap()]).is_err());
        assert_eq!(pin_addresses(&[private]), Ok(private));
    }

    #[test]
    fn every_request_resolves_again_and_reaches_only_the_pinned_peer() {
        let mock = serve(vec![
            reply("200 OK", &[], r#"{"version":"2.7.3"}"#),
            reply("200 OK", &[], r#"{"version":"2.7.3"}"#),
        ]);
        let private = mock.address;
        let public = SocketAddr::new("1.1.1.1".parse().unwrap(), private.port());
        let other_port = SocketAddr::new(private.ip(), private.port() + 1);
        let client = confirmed(
            &format!("http://seerr.test:{}", private.port()),
            answers(vec![
                vec![private],
                vec![public],
                vec![private, public],
                vec![other_port],
                vec![],
                vec![private],
            ]),
        );
        run(async {
            assert_eq!(client.status().await.unwrap(), "2.7.3");
            for _ in 0..4 {
                assert_eq!(client.status().await, Err(Error::Policy));
            }
            assert_eq!(client.status().await.unwrap(), "2.7.3");
        });
        assert_eq!(mock.seen.lock().unwrap().len(), 2);
    }

    #[test]
    fn private_http_needs_consent_for_the_exact_endpoint() {
        let endpoint = Url::parse("http://seerr.home.test:5055/").unwrap();
        let changed = endpoint.join("requests/").unwrap();
        let resolve = system_resolver();
        assert!(matches!(
            Client::new(&endpoint, None, resolve.clone()),
            Err(Error::Confirm)
        ));
        assert!(matches!(
            Client::new(&changed, Some(&endpoint), resolve.clone()),
            Err(Error::Confirm)
        ));
        let without_slash = Url::parse("http://seerr.home.test:5055").unwrap();
        assert!(Client::new(&without_slash, Some(&endpoint), resolve.clone()).is_ok());
        let secure = Url::parse("https://seerr.example.test/base").unwrap();
        let client = Client::new(&secure, None, resolve.clone()).unwrap();
        assert_eq!(
            client.endpoint().as_str(),
            "https://seerr.example.test/base/"
        );
        let credentials = Url::parse("https://user:secret@seerr.example.test/").unwrap();
        assert!(matches!(
            Client::new(&credentials, None, resolve),
            Err(Error::Invalid)
        ));
    }

    #[test]
    fn redirects_are_reported_and_never_followed() {
        let mock = serve(vec![
            reply("302 Found", &["Location: https://elsewhere.test/"], "{}"),
            reply("200 OK", &[], r#"{"version":"x"}"#),
        ]);
        let client = confirmed(&format!("http://{}", mock.address), system_resolver());
        run(async {
            assert_eq!(client.status().await, Err(Error::Redirect));
        });
        assert_eq!(mock.seen.lock().unwrap().len(), 1);
        for (status, error) in [
            (StatusCode::TEMPORARY_REDIRECT, Error::Redirect),
            (StatusCode::UNAUTHORIZED, Error::Unauthorized),
            (StatusCode::FORBIDDEN, Error::Forbidden),
            (StatusCode::NOT_FOUND, Error::NotFound),
            (StatusCode::CONFLICT, Error::Conflict),
            (StatusCode::BAD_GATEWAY, Error::Status(502)),
        ] {
            assert_eq!(check_response(status), Err(error));
        }
        assert_eq!(check_response(StatusCode::CREATED), Ok(()));
    }

    #[test]
    fn plex_sign_in_keeps_only_the_cookie_and_sends_it_below_the_endpoint() {
        let mock = serve(vec![
            reply(
                "200 OK",
                &["Set-Cookie: connect.sid=s%3Aabc.def; Path=/; HttpOnly"],
                r#"{"id":7,"email":"x@example.test","displayName":"Joe","plexToken":"never-read"}"#,
            ),
            reply("200 OK", &[], r#"{"id":7,"username":"joe"}"#),
            reply("200 OK", &[], r#"{"status":"ok"}"#),
        ]);
        let client = confirmed(&format!("http://{}/seerr", mock.address), system_resolver());
        run(async {
            let (cookie, user) = client.sign_in("plex-credential").await.unwrap();
            assert_eq!(cookie.as_str(), "connect.sid=s%3Aabc.def");
            assert_eq!(
                user,
                User {
                    id: 7,
                    name: "Joe".into()
                }
            );
            assert_eq!(client.me(&cookie).await.unwrap().name, "joe");
            client.sign_out(&cookie).await.unwrap();
        });
        let seen = mock.seen.lock().unwrap();
        assert!(seen[0].starts_with("POST /seerr/api/v1/auth/plex HTTP/1.1"));
        assert!(seen[0].ends_with(r#"{"authToken":"plex-credential"}"#));
        assert!(!seen[0].to_ascii_lowercase().contains("cookie:"));
        assert!(seen[1].starts_with("GET /seerr/api/v1/auth/me "));
        assert!(seen[1].contains("cookie: connect.sid=s%3Aabc.def"));
        assert!(seen[2].starts_with("POST /seerr/api/v1/auth/logout "));
    }

    #[test]
    fn a_sign_in_without_a_session_cookie_is_malformed() {
        let mock = serve(vec![reply("200 OK", &[], r#"{"id":7}"#)]);
        let client = confirmed(&format!("http://{}", mock.address), system_resolver());
        run(async {
            assert_eq!(
                client.sign_in("plex-credential").await.err(),
                Some(Error::Malformed)
            );
        });
    }

    #[test]
    fn requests_send_the_documented_body_and_map_the_answers() {
        let created = r#"{"id":31,"status":1,"type":"tv","is4k":false,"seasons":[{"seasonNumber":0,"status":1}]}"#;
        let mock = serve(vec![
            reply("201 Created", &[], r#"{"id":30,"status":2,"type":"movie"}"#),
            reply("201 Created", &[], created),
            reply(
                "202 Accepted",
                &[],
                r#"{"message":"No seasons available to request"}"#,
            ),
            reply("409 Conflict", &[], r#"{"message":"duplicate"}"#),
            reply("403 Forbidden", &[], r#"{"message":"quota"}"#),
        ]);
        let client = confirmed(&format!("http://{}", mock.address), system_resolver());
        run(async {
            assert_eq!(
                client.request("c=1", MediaKind::Movie, 603, &[]).await,
                Ok(Submitted::Created(RequestState::Approved))
            );
            assert_eq!(
                client.request("c=1", MediaKind::Show, 1399, &[0, 2]).await,
                Ok(Submitted::Created(RequestState::Pending))
            );
            assert_eq!(
                client.request("c=1", MediaKind::Show, 1399, &[1]).await,
                Ok(Submitted::NothingToRequest)
            );
            assert_eq!(
                client.request("c=1", MediaKind::Movie, 603, &[]).await,
                Err(Error::Conflict)
            );
            assert_eq!(
                client.request("c=1", MediaKind::Movie, 603, &[]).await,
                Err(Error::Forbidden)
            );
            assert_eq!(
                client.request("c=1", MediaKind::Show, 1399, &[]).await,
                Err(Error::Invalid)
            );
        });
        let seen = mock.seen.lock().unwrap();
        assert_eq!(seen.len(), 5);
        let body = |index: usize| -> serde_json::Value {
            serde_json::from_str(seen[index].split("\r\n\r\n").nth(1).unwrap()).unwrap()
        };
        assert_eq!(
            body(0),
            json!({"mediaType": "movie", "mediaId": 603, "is4k": false})
        );
        assert_eq!(
            body(1),
            json!({"mediaType": "tv", "mediaId": 1399, "is4k": false, "seasons": [0, 2]})
        );
    }

    #[test]
    fn discovery_lists_keep_films_and_series_with_their_status() {
        let list: Results<RawTitle> = serde_json::from_value(json!({
            "page": 1,
            "results": [
                {"id": 603, "mediaType": "movie", "title": "The Matrix", "releaseDate": "1999-03-30",
                 "posterPath": "/poster.jpg", "backdropPath": "/../escape.jpg",
                 "mediaInfo": {"status": 5, "requests": []}},
                {"id": 1399, "mediaType": "tv", "name": "Game of Thrones", "firstAirDate": "2011-04-17",
                 "mediaInfo": {"status": 2, "requests": [
                     {"id": 4, "status": 3, "is4k": false}, {"id": 9, "status": 1, "is4k": false},
                     {"id": 12, "status": 2, "is4k": true}]}},
                {"id": 31, "mediaType": "person", "name": "Someone"},
                {"id": 603, "mediaType": "movie", "title": "The Matrix"},
                {"id": 77, "mediaType": "movie", "title": "Untracked"},
                {"id": 78, "mediaType": "movie", "title": "Blocklisted", "mediaInfo": {"status": 6}},
                {"id": 79, "mediaType": "movie", "title": "Future", "mediaInfo": {"status": 9}},
            ]
        }))
        .unwrap();
        let titles = titles(list.results, None);
        let summary: Vec<_> = titles
            .iter()
            .map(|title| {
                (
                    title.media_type,
                    title.id,
                    title.availability,
                    title.request,
                )
            })
            .collect();
        assert_eq!(
            summary,
            [
                ("movie", 603, Availability::Available, None),
                (
                    "tv",
                    1399,
                    Availability::Pending,
                    Some(RequestState::Pending)
                ),
                ("movie", 77, Availability::Untracked, None),
                ("movie", 78, Availability::Removed, None),
                ("movie", 79, Availability::Unknown, None),
            ]
        );
        assert_eq!(titles[0].year.as_deref(), Some("1999"));
        assert_eq!(
            titles[0].poster.as_deref(),
            Some("https://image.tmdb.org/t/p/w500/poster.jpg")
        );
        assert_eq!(titles[0].backdrop, None);
        let popular: Results<RawTitle> =
            serde_json::from_value(json!({"results": [{"id": 5, "title": "No type"}]})).unwrap();
        assert_eq!(
            super::titles(popular.results, Some(MediaKind::Movie))[0].media_type,
            "movie"
        );
    }

    #[test]
    fn series_detail_offers_only_open_seasons_including_specials() {
        let raw: RawDetail = serde_json::from_value(json!({
            "id": 1399, "name": "Game of Thrones", "episodeRunTime": [55],
            "genres": [{"name": "Drama"}],
            "credits": {"cast": [{"name": "Emilia Clarke", "character": "Daenerys", "profilePath": "/e.jpg"}]},
            "seasons": [
                {"seasonNumber": 0, "name": "Specials", "episodeCount": 3},
                {"seasonNumber": 1, "name": "Season 1", "episodeCount": 10},
                {"seasonNumber": 2, "name": "Season 2", "episodeCount": 10},
                {"seasonNumber": 3, "name": "Season 3", "episodeCount": 10},
                {"seasonNumber": 4, "name": "Season 4", "episodeCount": 10}
            ],
            "mediaInfo": {
                "status": 4,
                "seasons": [{"seasonNumber": 1, "status": 5}, {"seasonNumber": 4, "status": 7}],
                "requests": [
                    {"id": 1, "status": 2, "seasons": [{"seasonNumber": 2, "status": 2}]},
                    {"id": 2, "status": 3, "seasons": [{"seasonNumber": 3, "status": 3}]}
                ]
            }
        }))
        .unwrap();
        let detail = Detail::from_raw(raw, MediaKind::Show);
        let seasons: Vec<_> = detail
            .seasons
            .iter()
            .map(|season| {
                (
                    season.number,
                    season.availability,
                    season.request,
                    season.requestable,
                )
            })
            .collect();
        assert_eq!(
            seasons,
            [
                (0, Availability::Untracked, None, true),
                (1, Availability::Available, None, false),
                (
                    2,
                    Availability::Untracked,
                    Some(RequestState::Approved),
                    false
                ),
                (
                    3,
                    Availability::Untracked,
                    Some(RequestState::Declined),
                    true
                ),
                (4, Availability::Deleted, None, true),
            ]
        );
        assert!(detail.requestable);
        assert_eq!(detail.title.availability, Availability::Partial);
        assert_eq!(detail.title.request, Some(RequestState::Declined));
        assert_eq!(detail.runtime, Some(55));
        assert_eq!(
            detail.cast[0].photo.as_deref(),
            Some("https://image.tmdb.org/t/p/w185/e.jpg")
        );
    }

    #[test]
    fn a_film_in_the_library_or_already_requested_is_not_offered() {
        let detail = |media: serde_json::Value| {
            let raw: RawDetail = serde_json::from_value(
                json!({"id": 603, "title": "The Matrix", "mediaInfo": media}),
            )
            .unwrap();
            Detail::from_raw(raw, MediaKind::Movie)
        };
        assert!(detail(serde_json::Value::Null).requestable);
        assert!(!detail(json!({"status": 5})).requestable);
        assert!(!detail(json!({"status": 1, "requests": [{"id": 3, "status": 1}]})).requestable);
        assert!(detail(json!({"status": 1, "requests": [{"id": 3, "status": 3}]})).requestable);
        let mut open = detail(serde_json::Value::Null);
        open.place("inLibrary", Some("10".into()));
        assert!(!open.requestable);
        assert_eq!(open.title.library_key.as_deref(), Some("10"));
    }

    #[test]
    fn request_lists_need_the_media_type_and_tmdb_id() {
        let page: RequestPage = serde_json::from_value(json!({
            "pageInfo": {"page": 1, "pages": 1, "results": 3},
            "results": [
                {"id": 3, "status": 1, "type": "movie", "media": {"tmdbId": 603}},
                {"id": 2, "status": 4, "media": {"tmdbId": 1399, "mediaType": "tv"}},
                {"id": 1, "status": 2, "media": {"tmdbId": 5}},
            ]
        }))
        .unwrap();
        let requests: Vec<_> = page
            .results
            .into_iter()
            .filter_map(Request::from_raw)
            .collect();
        assert_eq!(
            requests,
            [
                Request {
                    kind: MediaKind::Movie,
                    tmdb_id: 603,
                    state: RequestState::Pending
                },
                Request {
                    kind: MediaKind::Show,
                    tmdb_id: 1399,
                    state: RequestState::Failed
                },
            ]
        );
    }

    #[test]
    fn only_plain_tmdb_image_paths_become_addresses() {
        assert_eq!(
            tmdb_image(Some("/a-b_c.jpg".into()), "w500").as_deref(),
            Some("https://image.tmdb.org/t/p/w500/a-b_c.jpg")
        );
        for path in [
            "a.jpg",
            "//evil.test/a.jpg",
            "/a/../b.jpg",
            "/a?b=1",
            "/a%2F.jpg",
            "",
        ] {
            assert_eq!(tmdb_image(Some(path.into()), "w500"), None, "{path}");
        }
    }

    #[test]
    fn entered_endpoints_are_assessed_without_contacting_them() {
        assert_eq!(
            assess(" seerr.example.test "),
            Assessment::Secure {
                endpoint: "https://seerr.example.test/".into()
            }
        );
        assert_eq!(
            assess("http://192.168.10.8:5055"),
            Assessment::PrivateHttp {
                endpoint: "http://192.168.10.8:5055/".into(),
                resolves: false
            }
        );
        assert_eq!(
            assess("http://seerr.home.arpa:5055/seerr"),
            Assessment::PrivateHttp {
                endpoint: "http://seerr.home.arpa:5055/seerr/".into(),
                resolves: true
            }
        );
        assert_eq!(
            assess("http://[fd00::8]:5055"),
            Assessment::PrivateHttp {
                endpoint: "http://[fd00::8]:5055/".into(),
                resolves: false
            }
        );
        for (input, reason) in [
            ("http://8.8.8.8:5055", "publicHttp"),
            ("ftp://seerr.example.test", "scheme"),
            ("https://user:secret@seerr.example.test", "invalid"),
            ("https://seerr.example.test/?token=1", "invalid"),
            ("http://", "invalid"),
            ("", "invalid"),
        ] {
            assert_eq!(assess(input), Assessment::Rejected { reason }, "{input}");
        }
    }
}
