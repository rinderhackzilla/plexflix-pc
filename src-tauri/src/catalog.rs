//! Read and watch-state requests against the verified PMS route (Stage 2 catalog).
//!
//! Every request goes to the connection the identity probe verified, with the
//! server credential of the active profile. Identifiers from the UI are passed
//! as single path segments or query values, never spliced into paths.

use reqwest::{Method, Url, header};
use serde::{Deserialize, Deserializer, Serialize};

use crate::plex::{Connection, Error, Plex, Result, check, decode, send};

/// Largest artwork response accepted from the PMS.
const ARTWORK_LIMIT: usize = 8 * 1024 * 1024;

/// Kinds shown in film and series browsing, Home rows and search. Music and
/// photo libraries stay visible in the sidebar but are not mixed into these.
const VIDEO_KINDS: [&str; 4] = ["movie", "show", "season", "episode"];

fn lenient_id<'de, D: Deserializer<'de>>(
    deserializer: D,
) -> std::result::Result<Option<String>, D::Error> {
    #[derive(Deserialize)]
    #[serde(untagged)]
    enum Id {
        Text(String),
        Number(u64),
    }
    Ok(Option::<Id>::deserialize(deserializer)?.map(|id| match id {
        Id::Text(text) => text,
        Id::Number(number) => number.to_string(),
    }))
}

#[derive(Clone, Debug, Default, Deserialize, Serialize)]
pub(crate) struct Tag {
    pub tag: String,
}

#[derive(Clone, Debug, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Person {
    #[serde(default, deserialize_with = "lenient_id")]
    pub id: Option<String>,
    pub tag: String,
    #[serde(default)]
    pub role: Option<String>,
    #[serde(default)]
    pub thumb: Option<String>,
}

/// An image Plex lists for an item; newer servers name the title logo `clearLogo`.
#[derive(Clone, Debug, Default, Deserialize, Serialize)]
pub(crate) struct Image {
    #[serde(default, rename(deserialize = "type", serialize = "kind"))]
    pub kind: String,
    #[serde(default)]
    pub url: String,
}

/// External identifier such as `tmdb://603`, used later for exact Seerr matching.
#[derive(Clone, Debug, Default, Deserialize, Serialize)]
pub(crate) struct Guid {
    #[serde(default)]
    pub id: String,
}

/// One version of a media item. File paths are deliberately not read.
#[derive(Clone, Debug, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Version {
    #[serde(default, deserialize_with = "lenient_id")]
    pub id: Option<String>,
    #[serde(default, deserialize_with = "lenient_id")]
    pub video_resolution: Option<String>,
    #[serde(default)]
    pub video_codec: Option<String>,
    #[serde(default)]
    pub audio_codec: Option<String>,
    #[serde(default)]
    pub audio_channels: Option<u32>,
    #[serde(default)]
    pub container: Option<String>,
    #[serde(default)]
    pub bitrate: Option<u64>,
    #[serde(default)]
    pub width: Option<u32>,
    #[serde(default)]
    pub height: Option<u32>,
    #[serde(default)]
    pub video_dynamic_range: Option<String>,
}

#[derive(Clone, Debug, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Item {
    #[serde(deserialize_with = "lenient_id")]
    pub rating_key: Option<String>,
    #[serde(rename = "type")]
    pub kind: String,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub original_title: Option<String>,
    #[serde(default)]
    pub year: Option<u32>,
    #[serde(default)]
    pub thumb: Option<String>,
    #[serde(default)]
    pub art: Option<String>,
    #[serde(default)]
    pub parent_thumb: Option<String>,
    #[serde(default)]
    pub grandparent_thumb: Option<String>,
    #[serde(default)]
    pub summary: Option<String>,
    #[serde(default)]
    pub tagline: Option<String>,
    #[serde(default)]
    pub content_rating: Option<String>,
    #[serde(default)]
    pub studio: Option<String>,
    #[serde(default)]
    pub rating: Option<f64>,
    #[serde(default)]
    pub audience_rating: Option<f64>,
    #[serde(default)]
    pub originally_available_at: Option<String>,
    #[serde(default)]
    pub duration: Option<u64>,
    #[serde(default)]
    pub view_offset: Option<u64>,
    #[serde(default)]
    pub view_count: Option<u32>,
    #[serde(default)]
    pub leaf_count: Option<u32>,
    #[serde(default)]
    pub viewed_leaf_count: Option<u32>,
    #[serde(default)]
    pub child_count: Option<u32>,
    #[serde(default)]
    pub index: Option<u32>,
    #[serde(default)]
    pub parent_index: Option<u32>,
    #[serde(default)]
    pub parent_title: Option<String>,
    #[serde(default, deserialize_with = "lenient_id")]
    pub parent_rating_key: Option<String>,
    #[serde(default)]
    pub grandparent_title: Option<String>,
    #[serde(default, deserialize_with = "lenient_id")]
    pub grandparent_rating_key: Option<String>,
    #[serde(default, rename = "librarySectionID", deserialize_with = "lenient_id")]
    pub library_section_id: Option<String>,
    #[serde(default)]
    pub added_at: Option<u64>,
    #[serde(default, rename(deserialize = "Genre", serialize = "genres"))]
    pub genres: Vec<Tag>,
    #[serde(default, rename(deserialize = "Director", serialize = "directors"))]
    pub directors: Vec<Tag>,
    #[serde(default, rename(deserialize = "Role", serialize = "cast"))]
    pub cast: Vec<Person>,
    #[serde(default, rename(deserialize = "Media", serialize = "versions"))]
    pub versions: Vec<Version>,
    #[serde(default, rename(deserialize = "Writer", serialize = "writers"))]
    pub writers: Vec<Tag>,
    #[serde(default, rename(deserialize = "Country", serialize = "countries"))]
    pub countries: Vec<Tag>,
    #[serde(default, rename(deserialize = "Image", serialize = "images"))]
    pub images: Vec<Image>,
    #[serde(default, rename(deserialize = "Guid", serialize = "guids"))]
    pub guids: Vec<Guid>,
    /// Kind of an extra, e.g. `trailer`, `behindTheScenes` or `deletedScene`.
    #[serde(default)]
    pub subtype: Option<String>,
    /// Episodes of one season added together, when Recently Added groups them.
    #[serde(default, skip_deserializing, skip_serializing_if = "Option::is_none")]
    pub new_episodes: Option<u32>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Page {
    pub items: Vec<Item>,
    pub offset: u64,
    /// Total for the whole listing when the PMS reports it.
    pub total: Option<u64>,
}

#[derive(Debug, Deserialize, Serialize)]
pub(crate) struct Choice {
    #[serde(deserialize_with = "lenient_id")]
    pub key: Option<String>,
    pub title: String,
    #[serde(default)]
    pub size: Option<u64>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Hub {
    pub title: String,
    pub kind: String,
    /// The PMS hub identifier, e.g. `movie.inprogress.1`.
    pub identifier: String,
    pub items: Vec<Item>,
}

#[derive(Deserialize)]
#[serde(rename_all = "PascalCase")]
struct Envelope<T> {
    media_container: T,
}

#[derive(Default, Deserialize)]
#[serde(rename_all = "camelCase")]
struct ItemList {
    #[serde(default)]
    total_size: Option<u64>,
    #[serde(default)]
    offset: Option<u64>,
    #[serde(default, rename = "Metadata")]
    metadata: Vec<Item>,
}

#[derive(Default, Deserialize)]
struct ChoiceList {
    #[serde(default, rename = "Directory")]
    directory: Vec<Choice>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct RawHub {
    #[serde(default)]
    title: String,
    #[serde(default)]
    hub_identifier: String,
    #[serde(default, rename = "type")]
    kind: String,
    #[serde(default, rename = "Metadata")]
    metadata: Vec<Item>,
}

#[derive(Default, Deserialize)]
struct HubList {
    #[serde(default, rename = "Hub")]
    hub: Vec<RawHub>,
}

/// Sort orders offered in library browsing. Anything else is rejected.
pub(crate) const SORTS: [&str; 6] = [
    "titleSort",
    "titleSort:desc",
    "addedAt:desc",
    "originallyAvailableAt:desc",
    "rating:desc",
    "lastViewedAt:desc",
];

#[derive(Clone, Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Browse {
    #[serde(default)]
    pub sort: Option<String>,
    #[serde(default)]
    pub genre: Option<String>,
    #[serde(default)]
    pub unwatched: bool,
}

impl Browse {
    fn apply(&self, url: &mut Url) -> Result<()> {
        let sort = self.sort.as_deref().unwrap_or("titleSort");
        if !SORTS.contains(&sort) {
            return Err(Error::InvalidResponse);
        }
        let mut query = url.query_pairs_mut();
        query.append_pair("sort", sort);
        if let Some(genre) = &self.genre {
            query.append_pair("genre", identifier(genre)?);
        }
        if self.unwatched {
            query.append_pair("unwatched", "1");
        }
        Ok(())
    }
}

/// Accepts PMS identifiers (section keys, rating keys, tag ids) only.
pub(crate) fn identifier(value: &str) -> Result<&str> {
    if !value.is_empty()
        && value.len() <= 64
        && value
            .bytes()
            .all(|byte| byte.is_ascii_alphanumeric() || byte == b'-' || byte == b'_')
    {
        Ok(value)
    } else {
        Err(Error::InvalidResponse)
    }
}

fn endpoint(connection: &Connection, segments: &[&str]) -> Url {
    let mut url = connection.root.clone();
    url.set_query(None);
    url.path_segments_mut()
        .expect("verified https root")
        .clear()
        .extend(segments);
    url
}

fn paginate(url: &mut Url, start: u64, size: u64) {
    url.query_pairs_mut()
        .append_pair("X-Plex-Container-Start", &start.to_string())
        .append_pair("X-Plex-Container-Size", &size.clamp(1, 200).to_string());
}

async fn get<T: serde::de::DeserializeOwned>(
    plex: &Plex,
    connection: &Connection,
    url: Url,
) -> Result<T> {
    let envelope: Envelope<T> = decode(send(plex.pms(Method::GET, connection, url)).await?).await?;
    Ok(envelope.media_container)
}

fn page(list: ItemList, start: u64) -> Page {
    Page {
        offset: list.offset.unwrap_or(start),
        total: list.total_size,
        items: list.metadata,
    }
}

pub(crate) fn is_video(item: &Item) -> bool {
    VIDEO_KINDS.contains(&item.kind.as_str())
}

pub(crate) async fn section_items(
    plex: &Plex,
    connection: &Connection,
    section: &str,
    browse: &Browse,
    start: u64,
    size: u64,
) -> Result<Page> {
    let mut url = endpoint(
        connection,
        &["library", "sections", identifier(section)?, "all"],
    );
    browse.apply(&mut url)?;
    paginate(&mut url, start, size);
    Ok(page(get(plex, connection, url).await?, start))
}

pub(crate) async fn section_collections(
    plex: &Plex,
    connection: &Connection,
    section: &str,
    start: u64,
    size: u64,
) -> Result<Page> {
    let mut url = endpoint(
        connection,
        &["library", "sections", identifier(section)?, "collections"],
    );
    paginate(&mut url, start, size);
    Ok(page(get(plex, connection, url).await?, start))
}

pub(crate) async fn section_genres(
    plex: &Plex,
    connection: &Connection,
    section: &str,
) -> Result<Vec<Choice>> {
    let url = endpoint(
        connection,
        &["library", "sections", identifier(section)?, "genre"],
    );
    let list: ChoiceList = get(plex, connection, url).await?;
    Ok(list.directory)
}

/// First letters with their counts, in the order the given sort lists them.
pub(crate) async fn section_letters(
    plex: &Plex,
    connection: &Connection,
    section: &str,
    browse: &Browse,
) -> Result<Vec<Choice>> {
    let mut url = endpoint(
        connection,
        &[
            "library",
            "sections",
            identifier(section)?,
            "firstCharacter",
        ],
    );
    browse.apply(&mut url)?;
    let list: ChoiceList = get(plex, connection, url).await?;
    Ok(list.directory)
}

pub(crate) async fn collection_items(
    plex: &Plex,
    connection: &Connection,
    collection: &str,
    start: u64,
    size: u64,
) -> Result<Page> {
    let mut url = endpoint(
        connection,
        &[
            "library",
            "collections",
            identifier(collection)?,
            "children",
        ],
    );
    paginate(&mut url, start, size);
    Ok(page(get(plex, connection, url).await?, start))
}

pub(crate) async fn metadata(plex: &Plex, connection: &Connection, key: &str) -> Result<Item> {
    let mut url = endpoint(connection, &["library", "metadata", identifier(key)?]);
    // Older servers ignore the parameter; newer ones only list external ids with it.
    url.query_pairs_mut().append_pair("includeGuids", "1");
    let list: ItemList = get(plex, connection, url).await?;
    list.metadata.into_iter().next().ok_or(Error::Status(404))
}

pub(crate) async fn children(plex: &Plex, connection: &Connection, key: &str) -> Result<Vec<Item>> {
    let mut items = Vec::new();
    // The PMS requires paging for children; read the whole season list in pages.
    loop {
        let start = items.len() as u64;
        let mut url = endpoint(
            connection,
            &["library", "metadata", identifier(key)?, "children"],
        );
        paginate(&mut url, start, 200);
        let list: ItemList = get(plex, connection, url).await?;
        let total = list.total_size;
        let received = list.metadata.len();
        items.extend(list.metadata);
        if received == 0
            || total.is_none_or(|total| items.len() as u64 >= total)
            || items.len() >= 5000
        {
            return Ok(items);
        }
    }
}

pub(crate) async fn similar(plex: &Plex, connection: &Connection, key: &str) -> Result<Vec<Item>> {
    let mut url = endpoint(
        connection,
        &["library", "metadata", identifier(key)?, "similar"],
    );
    url.query_pairs_mut().append_pair("count", "16");
    let list: ItemList = get(plex, connection, url).await?;
    Ok(list.metadata.into_iter().filter(is_video).collect())
}

/// Continue Watching as the PMS hub lists it; older servers only offer On Deck.
pub(crate) async fn continue_watching(plex: &Plex, connection: &Connection) -> Result<Vec<Item>> {
    let mut url = endpoint(connection, &["hubs", "continueWatching", "items"]);
    paginate(&mut url, 0, 40);
    let list: Result<ItemList> = get(plex, connection, url).await;
    let list = match list {
        Err(Error::Status(404)) => {
            let mut url = endpoint(connection, &["library", "onDeck"]);
            paginate(&mut url, 0, 40);
            get(plex, connection, url).await?
        }
        other => other?,
    };
    Ok(list.metadata.into_iter().filter(is_video).collect())
}

pub(crate) async fn recently_added(plex: &Plex, connection: &Connection) -> Result<Vec<Item>> {
    let mut url = endpoint(connection, &["library", "recentlyAdded"]);
    paginate(&mut url, 0, 60);
    let list: ItemList = get(plex, connection, url).await?;
    Ok(list.metadata.into_iter().filter(is_video).collect())
}

pub(crate) async fn search(plex: &Plex, connection: &Connection, query: &str) -> Result<Vec<Hub>> {
    let query = query.trim();
    if query.is_empty() || query.chars().count() > 200 {
        return Ok(Vec::new());
    }
    let mut url = endpoint(connection, &["hubs", "search"]);
    url.query_pairs_mut()
        .append_pair("query", query)
        .append_pair("limit", "20");
    let list: HubList = get(plex, connection, url).await?;
    Ok(video_hubs(list))
}

/// One page of a movie or series library with the external ids of each
/// item, for exact matching against Requests titles.
pub(crate) async fn section_identities(
    plex: &Plex,
    connection: &Connection,
    section: &str,
    start: u64,
) -> Result<Page> {
    let mut url = endpoint(
        connection,
        &["library", "sections", identifier(section)?, "all"],
    );
    url.query_pairs_mut().append_pair("includeGuids", "1");
    paginate(&mut url, start, 200);
    Ok(page(get(plex, connection, url).await?, start))
}

/// Plex Discover trending (`discover.provider.plex.tv/hubs/promoted`), as the
/// Android app reads it. Plex does not document this answer; it is read as
/// the usual Plex hub container and anything else is an invalid response.
pub(crate) async fn discover_promoted(plex: &Plex, token: &str) -> Result<Vec<Hub>> {
    let response = send(
        plex.request(
            Method::GET,
            "https://discover.provider.plex.tv/hubs/promoted",
        )
        .query(&[("includeGuids", "1")])
        .header("X-Plex-Token", token),
    )
    .await?;
    let envelope: Envelope<HubList> = decode(response).await?;
    Ok(video_hubs(envelope.media_container))
}

/// Hubs with their video items; hubs left empty are dropped.
fn video_hubs(list: HubList) -> Vec<Hub> {
    list.hub
        .into_iter()
        .map(|hub| Hub {
            title: hub.title,
            kind: hub.kind,
            identifier: hub.hub_identifier,
            items: hub.metadata.into_iter().filter(is_video).collect(),
        })
        .filter(|hub| !hub.items.is_empty())
        .collect()
}

/// A library's own hubs (its home on the PMS). Servers without section hubs
/// answer 404; that is an empty library home, not an error.
pub(crate) async fn section_hubs(
    plex: &Plex,
    connection: &Connection,
    section: &str,
) -> Result<Vec<Hub>> {
    let mut url = endpoint(connection, &["hubs", "sections", identifier(section)?]);
    url.query_pairs_mut().append_pair("count", "16");
    match get::<HubList>(plex, connection, url).await {
        Ok(list) => Ok(video_hubs(list)),
        Err(Error::Status(404)) => Ok(Vec::new()),
        Err(error) => Err(error),
    }
}

/// Section hubs that Home shows as recommendations. Hubs that repeat Home's
/// own Continue Watching and Recently Added rows are left out.
pub(crate) fn recommendation_hub(hub: &Hub) -> bool {
    let id = hub.identifier.to_ascii_lowercase();
    !["inprogress", "continue", "ondeck", "recentlyadded"]
        .iter()
        .any(|part| id.contains(part))
}

/// Trailers and other extras of a film or series. Playback follows ADR-007.
pub(crate) async fn extras(plex: &Plex, connection: &Connection, key: &str) -> Result<Vec<Item>> {
    let url = endpoint(
        connection,
        &["library", "metadata", identifier(key)?, "extras"],
    );
    match get::<ItemList>(plex, connection, url).await {
        Ok(list) => Ok(clips(list)),
        Err(Error::Status(404)) => Ok(Vec::new()),
        Err(error) => Err(error),
    }
}

fn clips(list: ItemList) -> Vec<Item> {
    list.metadata
        .into_iter()
        .filter(|item| item.kind == "clip")
        .collect()
}

/// Titles in one library that list a person in their cast. The `actor` filter
/// on the section listing is answered by current and older servers alike.
pub(crate) async fn person_items(
    plex: &Plex,
    connection: &Connection,
    section: &str,
    person: &str,
) -> Result<Vec<Item>> {
    let url = person_url(connection, section, person)?;
    let list: ItemList = get(plex, connection, url).await?;
    Ok(list.metadata.into_iter().filter(is_video).collect())
}

fn person_url(connection: &Connection, section: &str, person: &str) -> Result<Url> {
    let mut url = endpoint(
        connection,
        &["library", "sections", identifier(section)?, "all"],
    );
    url.query_pairs_mut()
        .append_pair("actor", identifier(person)?)
        .append_pair("sort", "originallyAvailableAt:desc");
    paginate(&mut url, 0, 200);
    Ok(url)
}

/// Recently Added lists every new episode. Episodes of one season collapse
/// into a season entry that counts them, so a new season is one card.
pub(crate) fn group_recent(items: Vec<Item>) -> Vec<Item> {
    let mut grouped: Vec<Item> = Vec::new();
    let mut seasons: std::collections::HashMap<String, usize> = std::collections::HashMap::new();
    for item in items {
        let season = (item.kind == "episode")
            .then(|| item.parent_rating_key.clone())
            .flatten();
        let Some(season) = season else {
            grouped.push(item);
            continue;
        };
        if let Some(&position) = seasons.get(&season) {
            let entry = &mut grouped[position];
            if entry.kind == "episode" {
                *entry = season_entry(entry);
            }
            entry.new_episodes = Some(entry.new_episodes.unwrap_or(1) + 1);
        } else {
            seasons.insert(season, grouped.len());
            grouped.push(item);
        }
    }
    grouped
}

fn season_entry(episode: &Item) -> Item {
    Item {
        rating_key: episode.parent_rating_key.clone(),
        kind: "season".into(),
        title: episode.parent_title.clone().unwrap_or_default(),
        thumb: episode
            .parent_thumb
            .clone()
            .or(episode.grandparent_thumb.clone()),
        art: episode.art.clone(),
        index: episode.parent_index,
        parent_title: episode.grandparent_title.clone(),
        parent_rating_key: episode.grandparent_rating_key.clone(),
        parent_thumb: episode.grandparent_thumb.clone(),
        library_section_id: episode.library_section_id.clone(),
        added_at: episode.added_at,
        new_episodes: Some(1),
        ..Item::default()
    }
}

/// The season to continue a series in: the first regular season that still
/// has unwatched episodes, specials only when nothing else is left.
pub(crate) fn next_season(seasons: &[Item]) -> Option<&Item> {
    let unfinished =
        |season: &&Item| season.leaf_count.unwrap_or(0) > season.viewed_leaf_count.unwrap_or(0);
    seasons
        .iter()
        .filter(|season| season.index != Some(0))
        .find(unfinished)
        .or_else(|| seasons.iter().find(unfinished))
}

/// The episode to continue with: a started one first, then the first unwatched.
pub(crate) fn next_episode(episodes: &[Item]) -> Option<&Item> {
    let unwatched = |episode: &&Item| episode.view_count.unwrap_or(0) == 0;
    episodes
        .iter()
        .filter(unwatched)
        .find(|episode| episode.view_offset.unwrap_or(0) > 0)
        .or_else(|| episodes.iter().find(unwatched))
}

/// Marks an item watched or unwatched on the PMS.
pub(crate) async fn set_watched(
    plex: &Plex,
    connection: &Connection,
    key: &str,
    watched: bool,
) -> Result<()> {
    let action = if watched { "scrobble" } else { "unscrobble" };
    let mut url = endpoint(connection, &[":", action]);
    url.query_pairs_mut()
        .append_pair("key", identifier(key)?)
        .append_pair("identifier", "com.plexapp.plugins.library");
    check(&send(plex.pms(Method::GET, connection, url)).await?)
}

pub(crate) async fn remove_from_continue_watching(
    plex: &Plex,
    connection: &Connection,
    key: &str,
) -> Result<()> {
    let mut url = endpoint(connection, &["actions", "removeFromContinueWatching"]);
    url.query_pairs_mut()
        .append_pair("ratingKey", identifier(key)?);
    check(&send(plex.pms(Method::PUT, connection, url)).await?)
}

/// Accepts artwork paths of the PMS itself and Plex's own metadata images.
pub(crate) fn artwork_source(path: &str) -> Option<&str> {
    if path.starts_with('/') && !path.starts_with("//") && !path.contains("..") {
        return Some(path);
    }
    let url = Url::parse(path).ok()?;
    let host = url.host_str()?;
    // Plex's own image hosts, and TMDB artwork that Seerr titles reference.
    let known = host == "plex.tv" || host.ends_with(".plex.tv") || host == "image.tmdb.org";
    (url.scheme() == "https" && url.username().is_empty() && url.port().is_none() && known)
        .then_some(path)
}

pub(crate) struct Artwork {
    pub bytes: Vec<u8>,
    pub content_type: String,
}

/// Fetches artwork resized by the PMS photo transcoder.
pub(crate) async fn artwork(
    plex: &Plex,
    connection: &Connection,
    source: &str,
    width: u32,
    height: u32,
) -> Result<Artwork> {
    let source = artwork_source(source).ok_or(Error::InvalidResponse)?;
    let mut url = endpoint(connection, &["photo", ":", "transcode"]);
    url.query_pairs_mut()
        .append_pair("width", &width.clamp(16, 3840).to_string())
        .append_pair("height", &height.clamp(16, 2160).to_string())
        .append_pair("minSize", "1")
        .append_pair("upscale", "1");
    // Title logos need their transparency; everything else stays JPEG.
    if source.contains("clearLogo") {
        url.query_pairs_mut().append_pair("format", "png");
    }
    url.query_pairs_mut().append_pair("url", source);
    let response = send(
        plex.pms(Method::GET, connection, url)
            .header(header::ACCEPT, "image/*"),
    )
    .await?;
    check(&response)?;
    let content_type = response
        .headers()
        .get(header::CONTENT_TYPE)
        .and_then(|value| value.to_str().ok())
        .filter(|value| value.starts_with("image/"))
        .unwrap_or("image/jpeg")
        .to_owned();
    if response
        .content_length()
        .is_some_and(|length| length as usize > ARTWORK_LIMIT)
    {
        return Err(Error::InvalidResponse);
    }
    let bytes = response.bytes().await.map_err(|_| Error::Unreachable)?;
    if bytes.len() > ARTWORK_LIMIT {
        return Err(Error::InvalidResponse);
    }
    Ok(Artwork {
        bytes: bytes.to_vec(),
        content_type,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn connection() -> Connection {
        let servers: Vec<crate::plex::Server> = crate::plex::fixture_servers();
        Connection {
            root: servers[0].urls_for_tests()[0].clone(),
            server: servers[0].clone(),
        }
    }

    #[test]
    fn identifiers_cannot_change_the_request_path() {
        assert_eq!(identifier("12345"), Ok("12345"));
        for value in ["", "1/../2", "a b", "1?x=2", "%2F", &"9".repeat(65)] {
            assert!(identifier(value).is_err(), "{value}");
        }
        let url = endpoint(&connection(), &["library", "metadata", "42", "children"]);
        assert_eq!(url.path(), "/library/metadata/42/children");
        assert_eq!(url.query(), None);
    }

    #[test]
    fn browse_rejects_unknown_sorts_and_encodes_filters() {
        let mut url = endpoint(&connection(), &["library", "sections", "1", "all"]);
        Browse {
            sort: Some("addedAt:desc".into()),
            genre: Some("77".into()),
            unwatched: true,
        }
        .apply(&mut url)
        .unwrap();
        paginate(&mut url, 60, 500);
        assert_eq!(
            url.query(),
            Some(
                "sort=addedAt%3Adesc&genre=77&unwatched=1&X-Plex-Container-Start=60&X-Plex-Container-Size=200"
            )
        );
        let mut url = endpoint(&connection(), &["library", "sections", "1", "all"]);
        let invalid = Browse {
            sort: Some("title;drop".into()),
            ..Browse::default()
        };
        assert!(invalid.apply(&mut url).is_err());
    }

    #[test]
    fn catalog_fixture_uses_the_pms_wire_shape() {
        let envelope: Envelope<ItemList> =
            serde_json::from_str(include_str!("../fixtures/plex/section-all.json")).unwrap();
        let page = page(envelope.media_container, 0);
        assert_eq!(page.total, Some(3));
        assert_eq!(page.items.len(), 3);
        let film = &page.items[0];
        assert_eq!(film.rating_key.as_deref(), Some("101"));
        assert_eq!(film.kind, "movie");
        assert_eq!(film.genres[0].tag, "Drama");
        assert_eq!(film.cast[0].id.as_deref(), Some("5001"));
        assert_eq!(film.versions.len(), 2);
        assert_eq!(film.versions[0].video_resolution.as_deref(), Some("4k"));
        assert_eq!(film.versions[1].video_resolution.as_deref(), Some("1080"));
        assert_eq!(page.items[1].library_section_id.as_deref(), Some("1"));
        let json = serde_json::to_value(film).unwrap();
        assert_eq!(json["ratingKey"], "101");
        assert_eq!(json["genres"][0]["tag"], "Drama");
        assert_eq!(json["versions"][0]["videoCodec"], "hevc");
        assert!(json.get("Media").is_none());
        assert!(!json.to_string().contains("file"));
        assert!(!is_video(&page.items[2]));
    }

    #[test]
    fn search_hubs_keep_video_results_only() {
        let list: Envelope<HubList> =
            serde_json::from_str(include_str!("../fixtures/plex/search.json")).unwrap();
        let hubs: Vec<_> = list
            .media_container
            .hub
            .into_iter()
            .map(|hub| hub.metadata.into_iter().filter(is_video).count())
            .collect();
        assert_eq!(hubs, [1, 1, 0, 0]);
    }

    #[test]
    fn artwork_only_from_the_pms_plex_or_tmdb() {
        assert!(artwork_source("/library/metadata/101/thumb/1700000000").is_some());
        assert!(artwork_source("https://metadata-static.plex.tv/people/5001.jpg").is_some());
        assert!(artwork_source("https://image.tmdb.org/t/p/w500/poster.jpg").is_some());
        for value in [
            "//evil.example/a.jpg",
            "http://metadata-static.plex.tv/a.jpg",
            "https://plex.tv.evil.example/a.jpg",
            "https://image.tmdb.org.evil.example/a.jpg",
            "https://image.tmdb.org:8443/a.jpg",
            "https://user@image.tmdb.org/a.jpg",
            "/library/../../etc/passwd",
            "file:///C:/Windows/win.ini",
        ] {
            assert!(artwork_source(value).is_none(), "{value}");
        }
    }

    fn fixture<T: serde::de::DeserializeOwned>(json: &str) -> T {
        serde_json::from_str::<Envelope<T>>(json)
            .unwrap()
            .media_container
    }

    #[test]
    fn details_carry_logo_external_ids_writers_and_countries() {
        let list: ItemList = fixture(include_str!("../fixtures/plex/metadata-show.json"));
        let show = &list.metadata[0];
        let logo = show
            .images
            .iter()
            .find(|image| image.kind == "clearLogo")
            .unwrap();
        assert_eq!(logo.url, "/library/metadata/102/clearLogo/1700000000");
        assert!(artwork_source(&logo.url).is_some());
        assert_eq!(show.guids[1].id, "tmdb://102");
        assert_eq!(show.writers[0].tag, "Fixture Writer");
        assert_eq!(show.countries[0].tag, "Germany");
        assert_eq!(show.cast[1].id, None);
        let json = serde_json::to_value(show).unwrap();
        assert_eq!(json["images"][2]["kind"], "clearLogo");
        assert_eq!(json["guids"][1]["id"], "tmdb://102");
        assert!(json.get("newEpisodes").is_none());
    }

    #[test]
    fn next_up_prefers_started_then_first_unwatched_and_skips_specials() {
        let seasons: ItemList = fixture(include_str!("../fixtures/plex/seasons.json"));
        assert_eq!(
            next_season(&seasons.metadata).and_then(|season| season.rating_key.as_deref()),
            Some("202")
        );
        let only_specials: Vec<Item> = seasons
            .metadata
            .iter()
            .filter(|season| season.index != Some(2))
            .cloned()
            .collect();
        assert_eq!(
            next_season(&only_specials).and_then(|season| season.rating_key.as_deref()),
            Some("200")
        );
        let episodes: ItemList = fixture(include_str!("../fixtures/plex/episodes.json"));
        assert_eq!(
            next_episode(&episodes.metadata).and_then(|episode| episode.rating_key.as_deref()),
            Some("303")
        );
        let not_started: Vec<Item> = episodes
            .metadata
            .iter()
            .filter(|episode| episode.view_offset.is_none())
            .cloned()
            .collect();
        assert_eq!(
            next_episode(&not_started).and_then(|episode| episode.rating_key.as_deref()),
            Some("302")
        );
        let finished: Vec<Item> = episodes.metadata[..1].to_vec();
        assert!(next_episode(&finished).is_none());
    }

    #[test]
    fn recently_added_groups_episodes_of_one_season() {
        let list: ItemList = fixture(include_str!("../fixtures/plex/recently-added.json"));
        let grouped = group_recent(list.metadata);
        let keys: Vec<_> = grouped
            .iter()
            .map(|item| (item.kind.as_str(), item.rating_key.as_deref().unwrap()))
            .collect();
        assert_eq!(
            keys,
            [("season", "400"), ("movie", "101"), ("episode", "501")]
        );
        let season = &grouped[0];
        assert_eq!(season.new_episodes, Some(3));
        assert_eq!(season.title, "Season 3");
        assert_eq!(season.parent_title.as_deref(), Some("Fixture Series"));
        assert_eq!(season.parent_rating_key.as_deref(), Some("102"));
        assert_eq!(
            season.thumb.as_deref(),
            Some("/library/metadata/400/thumb/1")
        );
        assert_eq!(season.index, Some(3));
        assert_eq!(grouped[2].new_episodes, None);
        assert_eq!(serde_json::to_value(season).unwrap()["newEpisodes"], 3);
    }

    #[test]
    fn section_hubs_keep_ids_and_recommendations_skip_home_rows() {
        let list: HubList = fixture(include_str!("../fixtures/plex/hubs-section.json"));
        let hubs = video_hubs(list);
        let ids: Vec<_> = hubs.iter().map(|hub| hub.identifier.as_str()).collect();
        assert_eq!(
            ids,
            [
                "movie.inprogress.1",
                "movie.recentlyadded.1",
                "movie.toprated.1"
            ]
        );
        let recommended: Vec<_> = hubs
            .iter()
            .filter(|hub| recommendation_hub(hub))
            .map(|hub| hub.title.as_str())
            .collect();
        assert_eq!(recommended, ["Top Rated"]);
    }

    #[test]
    fn extras_are_clips_with_their_kind() {
        let list: ItemList = fixture(include_str!("../fixtures/plex/extras.json"));
        let extras = clips(list);
        assert_eq!(extras.len(), 2);
        assert_eq!(extras[0].subtype.as_deref(), Some("trailer"));
        assert_eq!(extras[1].subtype.as_deref(), Some("behindTheScenes"));
    }

    #[test]
    fn person_credits_filter_by_tag_id_only() {
        let url = person_url(&connection(), "1", "5001").unwrap();
        assert_eq!(url.path(), "/library/sections/1/all");
        assert_eq!(
            url.query(),
            Some(
                "actor=5001&sort=originallyAvailableAt%3Adesc&X-Plex-Container-Start=0&X-Plex-Container-Size=200"
            )
        );
        assert!(person_url(&connection(), "1", "5001&type=1").is_err());
        assert!(person_url(&connection(), "1/../2", "5001").is_err());
    }
}
