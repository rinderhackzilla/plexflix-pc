//! Exact matching between Requests (Seerr or Jellyseerr) titles and the PMS
//! catalog, as the Android app does it: by TMDB id and media type only. A
//! title counts as absent only when a complete catalog was read; a missing
//! id, an incomplete catalog or a same-title candidate without an id stays
//! unknown. The same answer gates requests and routing everywhere (PF-13).
//!
//! The Stage 4 Seerr client is the first caller; until then only the tests use it.
#![allow(dead_code)]

use std::collections::HashMap;

use crate::catalog::Item;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub(crate) enum MediaKind {
    Movie,
    Show,
}

impl MediaKind {
    /// The Seerr `mediaType` value.
    pub(crate) fn from_seerr(value: &str) -> Option<Self> {
        match value {
            "movie" => Some(Self::Movie),
            "tv" => Some(Self::Show),
            _ => None,
        }
    }

    pub(crate) fn from_plex(value: &str) -> Option<Self> {
        match value {
            "movie" => Some(Self::Movie),
            "show" => Some(Self::Show),
            _ => None,
        }
    }
}

#[derive(Debug, PartialEq, Eq)]
pub(crate) enum Presence {
    /// In the library; the PMS rating key to open.
    InLibrary(String),
    /// Confirmed absent: the catalog was read completely and has no such id.
    Absent,
    /// Not decidable; never treated as absent.
    Unknown,
}

/// TMDB id from a PMS GUID such as `tmdb://603`.
pub(crate) fn tmdb_id(item: &Item) -> Option<u64> {
    item.guids
        .iter()
        .find_map(|guid| guid.id.strip_prefix("tmdb://"))
        .and_then(|id| id.parse().ok())
        .filter(|id| *id > 0)
}

#[derive(Default)]
pub(crate) struct CatalogIndex {
    entries: HashMap<(MediaKind, u64), String>,
    complete: bool,
}

impl CatalogIndex {
    /// Builds the index from movie and show items. `complete` says that every
    /// page of every movie and series library was read without an error.
    pub(crate) fn new<'a>(items: impl IntoIterator<Item = &'a Item>, complete: bool) -> Self {
        let mut entries = HashMap::new();
        for item in items {
            let (Some(kind), Some(id), Some(key)) = (
                MediaKind::from_plex(&item.kind),
                tmdb_id(item),
                item.rating_key.as_ref(),
            ) else {
                continue;
            };
            // Duplicates across libraries keep the first item, as the catalog lists them.
            entries.entry((kind, id)).or_insert_with(|| key.clone());
        }
        Self { entries, complete }
    }

    pub(crate) fn lookup(&self, kind: MediaKind, tmdb: Option<u64>) -> Presence {
        let Some(id) = tmdb.filter(|id| *id > 0) else {
            return Presence::Unknown;
        };
        match self.entries.get(&(kind, id)) {
            Some(key) => Presence::InLibrary(key.clone()),
            None if self.complete => Presence::Absent,
            None => Presence::Unknown,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn item(kind: &str, key: &str, guids: &[&str]) -> Item {
        let guids: Vec<_> = guids
            .iter()
            .map(|id| serde_json::json!({ "id": id }))
            .collect();
        serde_json::from_value(serde_json::json!({
            "ratingKey": key, "type": kind, "title": "Same title", "Guid": guids,
        }))
        .unwrap()
    }

    #[test]
    fn matches_need_the_tmdb_id_and_the_media_type() {
        let items = [
            item("movie", "10", &["imdb://tt0133093", "tmdb://603"]),
            item("show", "20", &["tmdb://1399"]),
            item("movie", "30", &["tmdb://1399"]),
            item("movie", "40", &[]),
            item("episode", "50", &["tmdb://99"]),
        ];
        let index = CatalogIndex::new(&items, true);
        assert_eq!(
            index.lookup(MediaKind::Movie, Some(603)),
            Presence::InLibrary("10".into())
        );
        assert_eq!(
            index.lookup(MediaKind::Show, Some(1399)),
            Presence::InLibrary("20".into())
        );
        assert_eq!(
            index.lookup(MediaKind::Movie, Some(1399)),
            Presence::InLibrary("30".into())
        );
        assert_eq!(index.lookup(MediaKind::Show, Some(603)), Presence::Absent);
        assert_eq!(index.lookup(MediaKind::Show, Some(99)), Presence::Absent);
        assert_eq!(index.lookup(MediaKind::Movie, None), Presence::Unknown);
        assert_eq!(MediaKind::from_seerr("tv"), Some(MediaKind::Show));
        assert_eq!(MediaKind::from_seerr("person"), None);
    }

    #[test]
    fn an_incomplete_catalog_never_confirms_absence() {
        let items = [
            item("movie", "10", &["tmdb://603"]),
            item("movie", "11", &["tmdb://603"]),
        ];
        let index = CatalogIndex::new(&items, false);
        assert_eq!(
            index.lookup(MediaKind::Movie, Some(603)),
            Presence::InLibrary("10".into())
        );
        assert_eq!(index.lookup(MediaKind::Movie, Some(604)), Presence::Unknown);
        assert_eq!(index.lookup(MediaKind::Movie, Some(0)), Presence::Unknown);
    }
}
