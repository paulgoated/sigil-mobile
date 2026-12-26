use crate::models::{distinct, now_millis, Playlist, Source, Track};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::io;
use std::path::PathBuf;

const HISTORY: usize = 200;

#[derive(Debug, Default, Serialize, Deserialize)]
#[serde(default)]
struct Store {
    favorites: Vec<Track>,
    history: Vec<Track>,
    playlists: Vec<Playlist>,
    wave: Vec<Track>,
}

/// Favorites, history, playlists and the cached My Wave, stored as one JSON file.
/// The format is the one the Kotlin app writes, so existing libraries carry over.
///
/// Every change is written right away. A failed write is returned, with the change kept in memory.
pub struct Library {
    file: PathBuf,
    store: Store,
}

impl Library {
    pub fn open(file: impl Into<PathBuf>) -> Self {
        let file = file.into();
        let text = std::fs::read_to_string(&file).unwrap_or_default();
        let store = serde_json::from_str(&text).unwrap_or_else(|_| load_leniently(&text));
        Library { file, store }
    }

    pub fn favorites(&self) -> &[Track] {
        &self.store.favorites
    }

    pub fn history(&self) -> &[Track] {
        &self.store.history
    }

    pub fn playlists(&self) -> &[Playlist] {
        &self.store.playlists
    }

    pub fn wave(&self) -> &[Track] {
        &self.store.wave
    }

    // ── favorites & history ──

    pub fn is_favorite(&self, track: &Track) -> bool {
        contains(&self.store.favorites, track)
    }

    pub fn toggle_favorite(&mut self, track: &Track) -> io::Result<()> {
        if self.is_favorite(track) {
            self.store.favorites.retain(|t| t.key() != track.key());
        } else {
            self.store.favorites.insert(0, track.clone());
        }
        self.save()
    }

    pub fn record_play(&mut self, track: &Track) -> io::Result<()> {
        let history = &mut self.store.history;
        history.retain(|t| t.key() != track.key());
        history.insert(0, track.clone());
        history.truncate(HISTORY);
        self.save()
    }

    pub fn clear_history(&mut self) -> io::Result<()> {
        self.store.history.clear();
        self.save()
    }

    // ── playlists ──

    pub fn playlist(&self, id: &str) -> Option<&Playlist> {
        self.store.playlists.iter().find(|p| p.id == id)
    }

    /// Returns the new playlist's id.
    pub fn create_playlist(&mut self, name: &str, tracks: Vec<Track>) -> io::Result<String> {
        let name = name.trim();
        let id = uuid::Uuid::new_v4().to_string();
        self.store.playlists.insert(0, Playlist {
            id: id.clone(),
            name: if name.is_empty() { "New playlist" } else { name }.into(),
            tracks: distinct(tracks),
            created: now_millis(),
        });
        self.save()?;
        Ok(id)
    }

    pub fn rename_playlist(&mut self, id: &str, name: &str) -> io::Result<()> {
        let name = name.trim();
        self.update(id, |p| {
            if !name.is_empty() {
                p.name = name.into();
            }
        })
    }

    pub fn delete_playlist(&mut self, id: &str) -> io::Result<()> {
        self.store.playlists.retain(|p| p.id != id);
        self.save()
    }

    /// Adds unless the song is already in the playlist. Returns false if it was.
    pub fn add_to_playlist(&mut self, id: &str, track: &Track) -> io::Result<bool> {
        match self.playlist(id) {
            Some(p) if !contains(&p.tracks, track) => {}
            _ => return Ok(false),
        }
        self.update(id, |p| p.tracks.push(track.clone()))?;
        Ok(true)
    }

    pub fn remove_from_playlist(&mut self, id: &str, index: usize) -> io::Result<()> {
        self.update(id, |p| {
            if index < p.tracks.len() {
                p.tracks.remove(index);
            }
        })
    }

    pub fn move_in_playlist(&mut self, id: &str, from: usize, to: usize) -> io::Result<()> {
        self.update(id, |p| {
            if from < p.tracks.len() && to < p.tracks.len() {
                let t = p.tracks.remove(from);
                p.tracks.insert(to, t);
            }
        })
    }

    fn update(&mut self, id: &str, change: impl FnOnce(&mut Playlist)) -> io::Result<()> {
        if let Some(p) = self.store.playlists.iter_mut().find(|p| p.id == id) {
            change(p);
        }
        self.save()
    }

    // ── My Wave cache ──

    pub fn set_wave(&mut self, tracks: Vec<Track>) -> io::Result<()> {
        self.store.wave = tracks;
        self.save()
    }

    /// Written next to the real file first, so a crash can't leave half a library.
    fn save(&self) -> io::Result<()> {
        let tmp = self.file.with_extension("json.tmp");
        std::fs::write(&tmp, serde_json::to_vec(&self.store)?)?;
        std::fs::rename(tmp, &self.file)
    }
}

fn contains(list: &[Track], track: &Track) -> bool {
    list.iter().any(|t| t.source == track.source && t.id == track.id)
}

/// Reads song by song, skipping any this version doesn't know (e.g. written by another build).
fn load_leniently(text: &str) -> Store {
    let Ok(root) = serde_json::from_str::<Value>(text) else { return Store::default() };
    let tracks = |v: &Value| -> Vec<Track> {
        v.as_array().into_iter().flatten()
            .filter_map(|t| Track::deserialize(t).ok())
            // On the phone it's Android's number for the file, or the address of one in an added folder.
            .filter(|t| t.source != Source::Local || t.id.starts_with("content://") || t.id.chars().all(|c| c.is_ascii_digit()))
            .collect()
    };
    Store {
        favorites: tracks(&root["favorites"]),
        history: tracks(&root["history"]),
        wave: tracks(&root["wave"]),
        playlists: root["playlists"].as_array().into_iter().flatten()
            .filter_map(|p| Some(Playlist {
                id: p["id"].as_str()?.into(),
                name: p["name"].as_str().unwrap_or("Playlist").into(),
                tracks: tracks(&p["tracks"]),
                created: p["created"].as_i64().unwrap_or_else(now_millis),
            }))
            .collect(),
    }
}
