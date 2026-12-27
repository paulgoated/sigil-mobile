use crate::models::{distinct, now_millis, Source, Track};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::io::{self, Write};
use std::path::{Path, PathBuf};
use std::sync::{Arc, Condvar, Mutex, MutexGuard, PoisonError};
use std::time::{Duration, Instant};

const HISTORY: usize = 200;

/// Songs are shared, so a copy to save costs no texts.
pub type Songs = Vec<Arc<Track>>;

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct Playlist {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub tracks: Songs,
    #[serde(default = "now_millis")]
    pub created: i64,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
struct Store {
    favorites: Songs,
    history: Songs,
    playlists: Vec<Playlist>,
    wave: Songs,
}

/// What became of a list, for whoever has a copy of it. Nothing at all when it's as before.
#[derive(Debug, Default, PartialEq, Serialize)]
pub struct Edit {
    /// These places went away, counted before the change…
    #[serde(skip_serializing_if = "Vec::is_empty")]
    pub out: Vec<usize>,
    /// …then the song came in here…
    #[serde(skip_serializing_if = "Option::is_none")]
    pub put: Option<usize>,
    /// …and everything after this many went.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub keep: Option<usize>,
}

/// Favorites, history, playlists and the cached My Wave, stored as one JSON file.
/// The format is the one the Kotlin app writes, so existing libraries carry over.
///
/// Changes count at once and are written a moment later in the background, several in one go.
/// [`Library::flush`] and dropping it write what's left.
pub struct Library {
    store: Store,
    saver: Saver,
}

impl Library {
    pub fn open(file: impl Into<PathBuf>) -> Self {
        let file = file.into();
        let text = std::fs::read_to_string(&file).unwrap_or_default();
        let store = serde_json::from_str(&text).unwrap_or_else(|_| load_leniently(&text));
        Library { store, saver: Saver::new(file) }
    }

    pub fn favorites(&self) -> &[Arc<Track>] {
        &self.store.favorites
    }

    pub fn history(&self) -> &[Arc<Track>] {
        &self.store.history
    }

    pub fn playlists(&self) -> &[Playlist] {
        &self.store.playlists
    }

    pub fn wave(&self) -> &[Arc<Track>] {
        &self.store.wave
    }

    // ── favorites & history ──

    pub fn is_favorite(&self, track: &Track) -> bool {
        contains(&self.store.favorites, track)
    }

    pub fn toggle_favorite(&mut self, track: &Track) -> Edit {
        let mut edit = Edit { out: places(&self.store.favorites, track), ..Default::default() };
        if edit.out.is_empty() {
            edit.put = Some(0);
        }
        self.store.favorites = apply(&self.store.favorites, &edit, track);
        self.save();
        edit
    }

    pub fn record_play(&mut self, track: &Track) -> Edit {
        let edit = Edit { out: places(&self.store.history, track), put: Some(0), keep: Some(HISTORY) };
        self.store.history = apply(&self.store.history, &edit, track);
        self.save();
        edit
    }

    pub fn clear_history(&mut self) {
        self.store.history.clear();
        self.save();
    }

    // ── playlists ──

    pub fn playlist(&self, id: &str) -> Option<&Playlist> {
        self.store.playlists.iter().find(|p| p.id == id)
    }

    pub fn create_playlist(&mut self, name: &str, tracks: Vec<Track>) -> &Playlist {
        let name = name.trim();
        self.store.playlists.insert(0, Playlist {
            id: uuid::Uuid::new_v4().to_string(),
            name: if name.is_empty() { "New playlist" } else { name }.into(),
            tracks: distinct(tracks).into_iter().map(Arc::new).collect(),
            created: now_millis(),
        });
        self.save();
        &self.store.playlists[0]
    }

    /// Returns the name it has now. A blank one changes nothing.
    pub fn rename_playlist(&mut self, id: &str, name: &str) -> Option<String> {
        let name = name.trim();
        let p = self.find(id)?;
        if !name.is_empty() {
            p.name = name.into();
        }
        let name = p.name.clone();
        self.save();
        Some(name)
    }

    pub fn delete_playlist(&mut self, id: &str) {
        self.store.playlists.retain(|p| p.id != id);
        self.save();
    }

    /// Adds unless the song is already in the playlist.
    pub fn add_to_playlist(&mut self, id: &str, track: &Track) -> Edit {
        let Some(p) = self.find(id).filter(|p| !contains(&p.tracks, track)) else { return Edit::default() };
        let edit = Edit { put: Some(p.tracks.len()), ..Default::default() };
        p.tracks.push(Arc::new(track.clone()));
        self.save();
        edit
    }

    pub fn remove_from_playlist(&mut self, id: &str, index: usize) -> Edit {
        let Some(p) = self.find(id).filter(|p| index < p.tracks.len()) else { return Edit::default() };
        p.tracks.remove(index);
        self.save();
        Edit { out: vec![index], ..Default::default() }
    }

    /// The song that went out is the one that comes back in.
    pub fn move_in_playlist(&mut self, id: &str, from: usize, to: usize) -> Edit {
        let Some(p) = self.find(id).filter(|p| from.max(to) < p.tracks.len()) else { return Edit::default() };
        let t = p.tracks.remove(from);
        p.tracks.insert(to, t);
        self.save();
        Edit { out: vec![from], put: Some(to), keep: None }
    }

    fn find(&mut self, id: &str) -> Option<&mut Playlist> {
        self.store.playlists.iter_mut().find(|p| p.id == id)
    }

    // ── My Wave cache ──

    pub fn set_wave(&mut self, tracks: Vec<Track>) {
        self.store.wave = tracks.into_iter().map(Arc::new).collect();
        self.save();
    }

    // ── saving ──

    /// Everything, as in the file.
    pub fn to_json(&self) -> serde_json::Result<String> {
        serde_json::to_string(&self.store)
    }

    fn save(&self) {
        self.saver.later(self.store.clone());
    }

    /// Writes what isn't written yet, and waits for it.
    pub fn flush(&self) -> io::Result<()> {
        self.saver.flush()
    }

    /// Why the last write failed, once. What it had to write still counts, and goes with the next one.
    pub fn trouble(&self) -> Option<String> {
        self.saver.lock().error.take().map(|e| e.to_string())
    }
}

impl Drop for Library {
    fn drop(&mut self) {
        let _ = self.flush();
    }
}

/// Writes after this long without another change…
const QUIET: Duration = Duration::from_millis(300);
/// …but never later than this.
const LATEST: Duration = Duration::from_millis(1000);

#[derive(Default)]
struct Pending {
    store: Option<Store>,
    /// When the first and the last of the waiting changes came.
    times: Option<(Instant, Instant)>,
    hurry: bool,
    /// A thread is at it. It ends when there's nothing left to do.
    running: bool,
    error: Option<io::Error>,
}

struct Desk {
    file: PathBuf,
    pending: Mutex<Pending>,
    /// For the thread: another change, or hurry.
    news: Condvar,
    /// For those who wait: everything is written.
    done: Condvar,
}

struct Saver(Arc<Desk>);

impl Saver {
    fn new(file: PathBuf) -> Self {
        Saver(Arc::new(Desk { file, pending: Mutex::default(), news: Condvar::new(), done: Condvar::new() }))
    }

    fn lock(&self) -> MutexGuard<'_, Pending> {
        self.0.lock()
    }

    fn later(&self, store: Store) {
        let mut p = self.lock();
        let now = Instant::now();
        let first = p.times.map_or(now, |(first, _)| first);
        p.times = Some((first, now));
        let old = p.store.replace(store);
        if p.running {
            self.0.news.notify_all();
        } else {
            let desk = self.0.clone();
            p.running = std::thread::Builder::new().name("sigil-library".into()).spawn(move || desk.work()).is_ok();
            if !p.running {
                drop(p);
                self.0.work();
            }
        }
        drop(old);
    }

    fn flush(&self) -> io::Result<()> {
        let mut p = self.lock();
        if p.running {
            p.hurry = true;
            self.0.news.notify_all();
            p = self.0.done.wait_while(p, |p| p.running).unwrap_or_else(PoisonError::into_inner);
        }
        p.error.take().map_or(Ok(()), Err)
    }
}

impl Desk {
    fn lock(&self) -> MutexGuard<'_, Pending> {
        self.pending.lock().unwrap_or_else(PoisonError::into_inner)
    }

    fn work(&self) {
        let mut p = self.lock();
        while let Some((first, last)) = p.times {
            let due = (last + QUIET).min(first + LATEST);
            let left = due.saturating_duration_since(Instant::now());
            if !p.hurry && !left.is_zero() {
                p = self.news.wait_timeout(p, left).unwrap_or_else(PoisonError::into_inner).0;
                continue;
            }
            p.times = None;
            let store = p.store.take();
            drop(p);
            let error = store.and_then(|s| write(&self.file, &s).err());
            p = self.lock();
            p.error = error;
        }
        p.running = false;
        p.hurry = false;
        self.done.notify_all();
    }
}

/// Written next to the real file first and put on the disk for good, so neither a crash nor an
/// empty battery can leave half a library.
fn write(file: &Path, store: &Store) -> io::Result<()> {
    let tmp = file.with_extension("json.tmp");
    let mut out = std::fs::File::create(&tmp)?;
    out.write_all(&serde_json::to_vec(store)?)?;
    out.sync_all()?;
    std::fs::rename(tmp, file)
}

/// The places of this song.
fn places(list: &[Arc<Track>], track: &Track) -> Vec<usize> {
    list.iter().enumerate().filter(|(_, t)| same(t, track)).map(|(i, _)| i).collect()
}

fn apply(list: &[Arc<Track>], edit: &Edit, track: &Track) -> Songs {
    let mut new = Vec::with_capacity(list.len() + 1);
    new.extend(list.iter().enumerate().filter(|(i, _)| !edit.out.contains(i)).map(|(_, t)| t.clone()));
    if let Some(at) = edit.put {
        new.insert(at, Arc::new(track.clone()));
    }
    new.truncate(edit.keep.unwrap_or(usize::MAX));
    new
}

fn same(a: &Track, b: &Track) -> bool {
    a.source == b.source && a.id == b.id
}

fn contains(list: &[Arc<Track>], track: &Track) -> bool {
    list.iter().any(|t| same(t, track))
}

/// Reads song by song, skipping any this version doesn't know (e.g. written by another build).
fn load_leniently(text: &str) -> Store {
    let Ok(root) = serde_json::from_str::<Value>(text) else { return Store::default() };
    let tracks = |v: &Value| -> Songs {
        v.as_array().into_iter().flatten()
            .filter_map(|t| Track::deserialize(t).ok())
            // On the phone it's Android's number for the file, or the address of one in an added folder.
            .filter(|t| t.source != Source::Local || t.id.starts_with("content://") || t.id.chars().all(|c| c.is_ascii_digit()))
            .map(Arc::new)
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
