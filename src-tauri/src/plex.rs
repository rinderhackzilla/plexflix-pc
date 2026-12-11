use std::time::{Duration, SystemTime, UNIX_EPOCH};

use base64::{Engine, engine::general_purpose::URL_SAFE_NO_PAD};
use ed25519_dalek::{Signer, SigningKey};
use reqwest::{Client, Method, RequestBuilder, Response, StatusCode, Url, redirect};
use serde::{Deserialize, Serialize, de::DeserializeOwned};
use serde_json::{Value, json};
use zeroize::Zeroizing;

const CLOUD: &str = "https://clients.plex.tv";

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Error {
    Unauthorized,
    Forbidden,
    Expired,
    RateLimited,
    Unreachable,
    InvalidResponse,
    /// Any other non-success HTTP status. Kept distinct from `Unreachable` so a
    /// rejected request is not reported as a network failure.
    Status(u16),
}

impl Error {
    pub(crate) fn message(self) -> String {
        match self {
            Self::Unauthorized => {
                "Plex declined the session. Sign in again if it has expired.".into()
            }
            Self::Forbidden => {
                "Plex denied this action. Check the profile PIN or permissions.".into()
            }
            Self::Expired => "This sign-in attempt has expired.".into(),
            Self::RateLimited => "Plex is limiting requests. Try again shortly.".into(),
            Self::Unreachable => "Could not reach Plex. Try again.".into(),
            Self::InvalidResponse => "Plex returned an unexpected response.".into(),
            Self::Status(status) => format!("Plex rejected the request (HTTP {status})."),
        }
    }
}

pub(crate) type Result<T> = std::result::Result<T, Error>;

#[derive(Clone, Copy, Deserialize)]
#[serde(rename_all = "snake_case")]
pub(crate) enum SignInMethod {
    Qr,
    Browser,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Pin {
    pub id: u64,
    pub code: String,
    pub expires_in: u64,
}

#[derive(Deserialize)]
pub(crate) struct Account {
    pub uuid: String,
}

#[derive(Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Profile {
    pub uuid: String,
    pub title: String,
    #[serde(default, rename = "protected")]
    pub pin_required: bool,
}

#[derive(Deserialize)]
struct RawProfile {
    uuid: String,
    title: Option<String>,
    username: Option<String>,
    #[serde(default)]
    protected: bool,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct ProfileList {
    users: Vec<RawProfile>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Authorization {
    auth_token: Option<String>,
}

/// Response of `POST /api/v2/auth/token`. Plex documents the field as
/// `auth_token`, unlike the PIN exchange, which returns `authToken`.
#[derive(Deserialize)]
struct TokenGrant {
    #[serde(alias = "authToken")]
    auth_token: Option<String>,
}

#[derive(Deserialize)]
struct Nonce {
    nonce: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Resource {
    name: String,
    client_identifier: String,
    #[serde(default)]
    provides: Option<String>,
    access_token: Option<String>,
    #[serde(default)]
    connections: Vec<Candidate>,
}

#[derive(Deserialize)]
struct Candidate {
    uri: String,
    #[serde(default)]
    local: bool,
    #[serde(default)]
    relay: bool,
}

#[derive(Clone)]
pub(crate) struct Server {
    pub id: String,
    pub name: String,
    token: Zeroizing<String>,
    urls: Vec<Url>,
}

/// A verified route to one PMS: the server credential and the candidate URL
/// that last passed the identity check.
#[derive(Clone)]
pub(crate) struct Connection {
    pub server: Server,
    pub root: Url,
}

impl Server {
    /// Takes over a renewed access credential for the same server.
    pub(crate) fn with_credential_of(mut self, fresh: &Server) -> Self {
        self.token = fresh.token.clone();
        self.urls = fresh.urls.clone();
        self
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "PascalCase")]
struct Container<T> {
    media_container: T,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct PmsIdentity {
    machine_identifier: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "PascalCase")]
struct LibraryList {
    #[serde(default)]
    directory: Vec<Library>,
}

#[derive(Clone, Deserialize, Serialize)]
pub(crate) struct Library {
    #[serde(rename = "key")]
    pub id: String,
    pub title: String,
    #[serde(rename = "type")]
    pub kind: String,
}

pub(crate) struct Plex {
    http: Client,
    pub client_id: String,
    key: SigningKey,
}

impl Plex {
    pub(crate) fn new(
        client_id: String,
        key: SigningKey,
    ) -> std::result::Result<Self, reqwest::Error> {
        Ok(Self {
            http: Client::builder()
                .https_only(true)
                .redirect(redirect::Policy::none())
                .connect_timeout(Duration::from_secs(3))
                .timeout(Duration::from_secs(8))
                .build()?,
            client_id,
            key,
        })
    }

    pub(crate) fn request(&self, method: Method, url: impl reqwest::IntoUrl) -> RequestBuilder {
        self.http
            .request(method, url)
            .header("Accept", "application/json")
            .header("X-Plex-Client-Identifier", &self.client_id)
            .header("X-Plex-Product", "Plexflix")
            .header("X-Plex-Version", env!("CARGO_PKG_VERSION"))
            .header("X-Plex-Platform", "Windows")
            .header("X-Plex-Device", "Desktop")
    }

    pub(crate) async fn create_pin(&self) -> Result<Pin> {
        decode(
            send(
                self.request(Method::POST, format!("{CLOUD}/api/v2/pins"))
                    .json(&json!({"strong": false, "jwk": self.jwk()})),
            )
            .await?,
        )
        .await
    }

    pub(crate) fn authorize_url(method: SignInMethod, code: &str) -> String {
        match method {
            SignInMethod::Qr => {
                let mut url = Url::parse("https://plex.tv/link/").expect("fixed URL");
                url.query_pairs_mut().append_pair("pin", code);
                url.into()
            }
            SignInMethod::Browser => "https://plex.tv/link/".into(),
        }
    }

    pub(crate) async fn poll(&self, pin: &Pin) -> Result<Option<Zeroizing<String>>> {
        let proof = self.proof(&pin.code)?;
        let response = send(
            self.request(Method::GET, format!("{CLOUD}/api/v2/pins/{}", pin.id))
                .query(&[("code", pin.code.as_str()), ("deviceJWT", proof.as_str())]),
        )
        .await?;
        if response.status() == StatusCode::NOT_FOUND {
            return Err(Error::Expired);
        }
        let auth: Authorization = decode(response).await?;
        Ok(auth
            .auth_token
            .filter(|value| !value.is_empty())
            .map(Zeroizing::new))
    }

    pub(crate) async fn refresh(&self) -> Result<Zeroizing<String>> {
        let nonce: Nonce =
            decode(send(self.request(Method::GET, format!("{CLOUD}/api/v2/auth/nonce"))).await?)
                .await?;
        let proof = self.proof(&nonce.nonce)?;
        let auth: TokenGrant = decode(
            send(
                self.request(Method::POST, format!("{CLOUD}/api/v2/auth/token"))
                    .json(&refresh_body(&proof)),
            )
            .await?,
        )
        .await?;
        auth.auth_token
            .filter(|value| !value.is_empty())
            .map(Zeroizing::new)
            .ok_or(Error::InvalidResponse)
    }

    pub(crate) async fn account(&self, token: &str) -> Result<Account> {
        self.cloud_get("/api/v2/user", token).await
    }

    pub(crate) async fn profiles(&self, token: &str) -> Result<Vec<Profile>> {
        let list: ProfileList = self.cloud_get("/api/v2/home/users", token).await?;
        Ok(profiles_from_response(list))
    }

    pub(crate) async fn switch_profile(
        &self,
        token: &str,
        profile: &str,
        pin: &str,
    ) -> Result<Zeroizing<String>> {
        let mut url = Url::parse(CLOUD).expect("fixed URL");
        url.path_segments_mut()
            .expect("fixed URL")
            .extend(["api", "v2", "home", "users", profile, "switch"]);
        if !pin.is_empty() {
            url.query_pairs_mut().append_pair("pin", pin);
        }
        let auth: Authorization = decode(
            send(
                self.request(Method::POST, url)
                    .header("X-Plex-Token", token),
            )
            .await?,
        )
        .await?;
        auth.auth_token
            .filter(|value| !value.is_empty())
            .map(Zeroizing::new)
            .ok_or(Error::InvalidResponse)
    }

    pub(crate) async fn servers(&self, token: &str) -> Result<Vec<Server>> {
        let resources: Vec<Resource> = self
            .cloud_get(
                "/api/v2/resources?includeHttps=1&includeRelay=1&includeIPv6=1",
                token,
            )
            .await?;
        Ok(resources
            .into_iter()
            .filter_map(server_from_resource)
            .collect())
    }

    /// Finds a verified route to the server and reads its libraries.
    pub(crate) async fn connect(&self, server: &Server) -> Result<(Connection, Vec<Library>)> {
        tokio::time::timeout(Duration::from_secs(25), self.probe_candidates(server))
            .await
            .unwrap_or(Err(Error::Unreachable))
    }

    #[cfg(test)]
    pub(crate) async fn libraries(&self, server: &Server) -> Result<Vec<Library>> {
        self.connect(server).await.map(|(_, libraries)| libraries)
    }

    async fn probe_candidates(&self, server: &Server) -> Result<(Connection, Vec<Library>)> {
        let mut error = Error::Unreachable;
        // Probe small batches in preference order so multiple unreachable LAN routes
        // cannot prevent a later eligible connection from being tried.
        for batch in server.urls.chunks(3) {
            let probes = batch.iter().map(|root| self.probe_candidate(root, server));
            for result in futures_util::future::join_all(probes).await {
                match result {
                    Ok(found) => return Ok(found),
                    // Keep an authorization answer: it explains more than a timeout elsewhere.
                    Err(reason) => {
                        if !matches!(error, Error::Unauthorized | Error::Forbidden) {
                            error = reason;
                        }
                    }
                }
            }
        }
        Err(error)
    }

    async fn probe_candidate(
        &self,
        root: &Url,
        server: &Server,
    ) -> Result<(Connection, Vec<Library>)> {
        let identity: Container<PmsIdentity> = self.pms_get(root.clone(), server).await?;
        if identity.media_container.machine_identifier != server.id {
            return Err(Error::InvalidResponse);
        }
        let url = root
            .join("/library/sections")
            .map_err(|_| Error::InvalidResponse)?;
        let list: Container<LibraryList> = self.pms_get(url, server).await?;
        Ok((
            Connection {
                server: server.clone(),
                root: root.clone(),
            },
            list.media_container.directory,
        ))
    }

    /// Sends one request to the verified PMS route with the server credential.
    pub(crate) fn pms(&self, method: Method, connection: &Connection, url: Url) -> RequestBuilder {
        self.request(method, url)
            .header("X-Plex-Token", connection.server.token.as_str())
    }

    async fn pms_get<T: DeserializeOwned>(&self, url: Url, server: &Server) -> Result<T> {
        decode(
            send(
                self.request(Method::GET, url)
                    .header("X-Plex-Token", server.token.as_str()),
            )
            .await?,
        )
        .await
    }

    async fn cloud_get<T: DeserializeOwned>(&self, path: &str, token: &str) -> Result<T> {
        decode(
            send(
                self.request(Method::GET, format!("{CLOUD}{path}"))
                    .header("X-Plex-Token", token),
            )
            .await?,
        )
        .await
    }

    fn jwk(&self) -> Value {
        let x = URL_SAFE_NO_PAD.encode(self.key.verifying_key().as_bytes());
        json!({"kty": "OKP", "crv": "Ed25519", "x": x, "kid": format!("plexflix-{}", &x[..12]), "alg": "EdDSA"})
    }

    fn proof(&self, nonce: &str) -> Result<Zeroizing<String>> {
        let jwk = self.jwk();
        let header = json!({"typ": "JWT", "alg": "EdDSA", "kid": jwk["kid"], "jwk": jwk});
        let now = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map_err(|_| Error::InvalidResponse)?
            .as_secs();
        let claims = json!({"aud": "plex.tv", "iss": self.client_id, "scope": "username,friendly_name",
            "nonce": nonce, "iat": now, "exp": now + 300});
        let signing_input = format!(
            "{}.{}",
            URL_SAFE_NO_PAD.encode(header.to_string()),
            URL_SAFE_NO_PAD.encode(claims.to_string())
        );
        let signature = self.key.sign(signing_input.as_bytes());
        Ok(Zeroizing::new(format!(
            "{signing_input}.{}",
            URL_SAFE_NO_PAD.encode(signature.to_bytes())
        )))
    }
}

/// Body of `POST /api/v2/auth/token`. The refresh exchange takes the signed
/// device JWT as `jwt`; only the PIN exchange uses the `deviceJWT` query name.
fn refresh_body(proof: &str) -> Value {
    json!({ "jwt": proof })
}

fn server_from_resource(resource: Resource) -> Option<Server> {
    let token = Zeroizing::new(resource.access_token.filter(|value| !value.is_empty())?);
    if resource.client_identifier.is_empty()
        || !resource
            .provides
            .as_deref()?
            .split(',')
            .any(|role| role.trim() == "server")
    {
        return None;
    }
    let mut candidates: Vec<_> = resource
        .connections
        .into_iter()
        .filter_map(|candidate| {
            let url = Url::parse(&candidate.uri).ok()?;
            if url.scheme() != "https"
                || url.host().is_none()
                || !url.username().is_empty()
                || url.password().is_some()
                || url.query().is_some()
                || url.fragment().is_some()
                || url.path() != "/"
            {
                return None;
            }
            let plex_direct = url
                .domain()
                .is_some_and(|host| host.ends_with(".plex.direct"));
            Some(((candidate.relay, !candidate.local, !plex_direct), url))
        })
        .collect();
    candidates.sort_by_key(|(rank, _)| *rank);
    Some(Server {
        id: resource.client_identifier,
        name: resource.name,
        token,
        urls: candidates.into_iter().map(|(_, url)| url).collect(),
    })
}

#[cfg(test)]
pub(crate) fn fixture_servers() -> Vec<Server> {
    let resources: Vec<Resource> =
        serde_json::from_str(include_str!("../fixtures/plex/resources.json")).expect("fixture");
    resources
        .into_iter()
        .filter_map(server_from_resource)
        .collect()
}

#[cfg(test)]
impl Server {
    pub(crate) fn urls_for_tests(&self) -> &[Url] {
        &self.urls
    }
}

fn profiles_from_response(list: ProfileList) -> Vec<Profile> {
    list.users
        .into_iter()
        .filter(|profile| !profile.uuid.is_empty())
        .map(|profile| Profile {
            uuid: profile.uuid,
            title: profile
                .title
                .filter(|title| !title.is_empty())
                .or(profile.username)
                .unwrap_or_else(|| "Plex Home profile".into()),
            pin_required: profile.protected,
        })
        .collect()
}

pub(crate) async fn send(request: RequestBuilder) -> Result<Response> {
    request.send().await.map_err(|_| Error::Unreachable)
}

/// Maps a response status without reading a body, for requests that return none.
pub(crate) fn check(response: &Response) -> Result<()> {
    match response.status() {
        status if status.is_success() => Ok(()),
        StatusCode::UNAUTHORIZED => Err(Error::Unauthorized),
        StatusCode::FORBIDDEN => Err(Error::Forbidden),
        StatusCode::TOO_MANY_REQUESTS => Err(Error::RateLimited),
        status => Err(Error::Status(status.as_u16())),
    }
}

/// Reads the `exp` claim of a Plex JWT without verifying it. Plex verifies the
/// credential; the client only uses the claim to renew before it lapses.
pub(crate) fn credential_expiry(token: &str) -> Option<u64> {
    let mut parts = token.split('.');
    let (_, payload, _) = (parts.next()?, parts.next()?, parts.next()?);
    if parts.next().is_some() {
        return None;
    }
    let claims: Value = serde_json::from_slice(&URL_SAFE_NO_PAD.decode(payload).ok()?).ok()?;
    claims.get("exp")?.as_u64()
}

pub(crate) fn now_seconds() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|elapsed| elapsed.as_secs())
        .unwrap_or_default()
}

pub(crate) async fn decode<T: DeserializeOwned>(response: Response) -> Result<T> {
    check(&response)?;
    response.json().await.map_err(|_| Error::InvalidResponse)
}

#[cfg(test)]
mod tests {
    use super::*;
    use ed25519_dalek::Signature;

    #[test]
    fn fixture_preserves_server_identity_and_https_preference() {
        let resources: Vec<Resource> =
            serde_json::from_str(include_str!("../fixtures/plex/resources.json")).unwrap();
        let servers: Vec<_> = resources
            .into_iter()
            .filter_map(server_from_resource)
            .collect();
        assert_eq!(
            servers
                .iter()
                .map(|server| server.id.as_str())
                .collect::<Vec<_>>(),
            ["one", "two"]
        );
        assert_eq!(servers[0].urls[0].host_str(), Some("local.plex.direct"));
        assert_eq!(servers[0].urls.len(), 2);
    }

    #[test]
    fn both_authorization_urls_and_signed_proof() {
        let key = SigningKey::from_bytes(&[7; 32]);
        let plex = Plex::new("fixture-client".into(), key).unwrap();
        assert_eq!(
            Plex::authorize_url(SignInMethod::Qr, "1234"),
            "https://plex.tv/link/?pin=1234"
        );
        assert_eq!(
            Plex::authorize_url(SignInMethod::Browser, "1234"),
            "https://plex.tv/link/"
        );
        let proof = plex.proof("fixture-nonce").unwrap();
        let (payload, signature) = proof.rsplit_once('.').unwrap();
        let decoded = URL_SAFE_NO_PAD.decode(signature).unwrap();
        let signature = Signature::from_slice(&decoded).unwrap();
        plex.key
            .verifying_key()
            .verify_strict(payload.as_bytes(), &signature)
            .unwrap();
        let claims: Value = serde_json::from_slice(
            &URL_SAFE_NO_PAD
                .decode(payload.split('.').nth(1).unwrap())
                .unwrap(),
        )
        .unwrap();
        assert_eq!(claims["nonce"], "fixture-nonce");
        assert_eq!(claims["aud"], "plex.tv");
        assert_eq!(claims["iss"], "fixture-client");
    }

    #[test]
    fn profile_and_library_fixtures_use_the_actual_wire_shape() {
        let list = serde_json::from_str(include_str!("../fixtures/plex/home.json")).unwrap();
        let profiles = profiles_from_response(list);
        assert_eq!(profiles.len(), 2);
        assert!(profiles[0].pin_required);
        assert_eq!(profiles[0].title, "Owner");
        assert_eq!(profiles[1].title, "Guest");
        let sections: Container<LibraryList> = serde_json::from_str(
            r#"{"MediaContainer":{"Directory":[{"key":"1","title":"Films","type":"movie"}]}}"#,
        )
        .unwrap();
        assert_eq!(sections.media_container.directory[0].id, "1");
    }

    #[test]
    fn refresh_exchange_uses_documented_field_names() {
        let body = refresh_body("signed-device-jwt");
        assert_eq!(body, json!({"jwt": "signed-device-jwt"}));
        let grant: TokenGrant = serde_json::from_str(r#"{"auth_token":"renewed"}"#).unwrap();
        assert_eq!(grant.auth_token.as_deref(), Some("renewed"));
        let grant: TokenGrant = serde_json::from_str(r#"{"authToken":"renewed"}"#).unwrap();
        assert_eq!(grant.auth_token.as_deref(), Some("renewed"));
    }

    #[test]
    fn credential_expiry_reads_only_well_formed_jwt_claims() {
        let claims = URL_SAFE_NO_PAD.encode(r#"{"exp":1800000000,"aud":"plex.tv"}"#);
        assert_eq!(
            credential_expiry(&format!("e30.{claims}.c2ln")),
            Some(1_800_000_000)
        );
        assert_eq!(credential_expiry("legacy-plex-token"), None);
        assert_eq!(credential_expiry(&format!("e30.{claims}")), None);
        assert_eq!(credential_expiry("e30.not-base64!.c2ln"), None);
        let no_exp = URL_SAFE_NO_PAD.encode(r#"{"aud":"plex.tv"}"#);
        assert_eq!(credential_expiry(&format!("e30.{no_exp}.c2ln")), None);
    }

    #[test]
    fn unexpected_status_is_not_reported_as_unreachable() {
        assert_eq!(
            Error::Status(400).message(),
            "Plex rejected the request (HTTP 400)."
        );
        assert_ne!(Error::Status(400), Error::Unreachable);
    }

    #[test]
    #[ignore = "makes live unauthenticated Plex PIN calls"]
    fn live_pin_creation_and_pending_poll() {
        tauri::async_runtime::block_on(async {
            for flow in ["QR", "browser link"] {
                let plex = Plex::new(
                    uuid::Uuid::new_v4().to_string(),
                    SigningKey::generate(&mut rand_core::OsRng),
                )
                .unwrap();
                let pin = plex.create_pin().await.unwrap();
                assert!(pin.expires_in > 0);
                assert_eq!(pin.code.len(), 4);
                assert!(plex.poll(&pin).await.unwrap().is_none());
                println!("{flow}: PIN created and signed poll returned pending");
            }
        });
    }

    #[test]
    #[ignore = "makes live read-only requests with an explicitly configured PLEX_TOKEN"]
    fn live_account_home_resources_and_libraries() {
        tauri::async_runtime::block_on(async {
            let token = Zeroizing::new(std::env::var("PLEX_TOKEN").expect("configure PLEX_TOKEN"));
            let plex = Plex::new(
                uuid::Uuid::new_v4().to_string(),
                SigningKey::generate(&mut rand_core::OsRng),
            )
            .unwrap();
            assert!(!plex.account(&token).await.unwrap().uuid.is_empty());
            assert!(!plex.profiles(&token).await.unwrap().is_empty());
            let servers = plex.servers(&token).await.unwrap();
            println!("Authorized server count: {}", servers.len());
            for server in &servers {
                match plex.libraries(server).await {
                    Ok(libraries) => {
                        println!("Verified HTTPS PMS, library count: {}", libraries.len());
                        return;
                    }
                    Err(error) => {
                        println!(
                            "Server probe reported {error:?}; HTTPS candidate count: {}",
                            server.urls.len()
                        );
                        for root in &server.urls {
                            let identity: Result<Container<PmsIdentity>> =
                                plex.pms_get(root.clone(), server).await;
                            match identity {
                                Ok(identity)
                                    if identity.media_container.machine_identifier == server.id =>
                                {
                                    let response = plex
                                        .pms_get::<Container<LibraryList>>(
                                            root.join("/library/sections").unwrap(),
                                            server,
                                        )
                                        .await;
                                    println!(
                                        "Identity matched; section result: {:?}",
                                        response.map(|value| value.media_container.directory.len())
                                    );
                                }
                                Ok(_) => println!("Identity did not match"),
                                Err(reason) => println!("Identity probe failed: {reason:?}"),
                            }
                        }
                    }
                }
            }
            panic!("No discovered PMS passed HTTPS identity and section checks");
        });
    }
}
