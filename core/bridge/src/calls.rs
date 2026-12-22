//! What Kotlin can call, by name. Arguments and answers are JSON.

use serde::de::DeserializeOwned;
use serde::Serialize;
use serde_json::{json, Value};
use sigil_core::cloud::Cloud;
use sigil_core::http::Http;
use sigil_core::library::Library;
use sigil_core::lyrics::{self, CustomLyrics, LyricLine};
use sigil_core::models::{Source, Track};
use sigil_core::{equalizer, importer, translator, wave, Error, Result};

/// What the app does for the core.
pub trait Host: Http {
    /// Searches on the phone. Called from several threads at once.
    fn search(&self, query: &str, source: Source) -> Result<Vec<Track>>;
    fn progress(&self, done: usize, total: usize);
}

pub struct Args(pub Value);

impl Args {
    fn get<T: DeserializeOwned>(&mut self, name: &str) -> Result<T> {
        serde_json::from_value(self.0[name].take()).map_err(|e| Error(format!("Bad argument {name}: {e}")))
    }
}

fn to_json(value: impl Serialize) -> Result<Value> {
    serde_json::to_value(value).map_err(|e| Error(e.to_string()))
}

fn disk(e: std::io::Error) -> Error {
    Error(format!("Couldn't save to the phone: {e}"))
}

pub fn call(name: &str, mut a: Args, host: Option<&dyn Host>) -> Result<Value> {
    let host = || host.ok_or_else(|| Error(format!("{name} needs a host")));
    match name {
        "importer.service" => to_json(importer::service(&a.get::<String>("link")?)),
        "importer.parseList" => to_json(importer::parse_list(&a.get::<String>("text")?)),
        "importer.read" => {
            let (name, songs) = importer::read(host()?, &a.get::<String>("link")?)?;
            Ok(json!({ "name": name, "songs": songs }))
        }
        "importer.match" => {
            let host = host()?;
            let wanted: Vec<importer::Wanted> = a.get("wanted")?;
            to_json(importer::find_all(&|q, s| host.search(q, s), &wanted, &|done, total| host.progress(done, total)))
        }

        "lyrics.fetch" => to_json(lyrics::fetch(host()?, &a.get("track")?)),
        "lyrics.parse" => to_json(lyrics::parse_any(&a.get::<String>("text")?)),
        "lyrics.toLrc" => to_json(lyrics::to_lrc(&a.get::<Vec<LyricLine>>("lines")?)),
        "ownLyrics.get" => to_json(own_lyrics(&mut a)?.get(&a.get("track")?)),
        "ownLyrics.has" => to_json(own_lyrics(&mut a)?.has(&a.get("track")?)),
        "ownLyrics.save" => {
            own_lyrics(&mut a)?.save(&a.get("track")?, &a.get::<String>("text")?).map_err(disk)?;
            Ok(Value::Null)
        }
        "translator.languages" => to_json(translator::LANGUAGES),
        "translator.translate" => {
            to_json(translator::translate(host()?, &a.get::<Vec<String>>("lines")?, &a.get::<String>("target")?))
        }

        "wave.seeds" => to_json(wave::seeds(&a.get::<Vec<Track>>("history")?, &a.get::<Vec<Track>>("liked")?)),
        "wave.mix" => to_json(wave::mix(&a.get::<Vec<Vec<Track>>>("lists")?, &a.get::<Vec<Track>>("history")?)),

        "cloud.health" => cloud(&mut a)?.health(host()?),
        "cloud.search" => to_json(cloud(&mut a)?.search(host()?, &a.get::<String>("query")?, a.get("source")?)?),
        "cloud.related" => to_json(cloud(&mut a)?.related(host()?, &a.get("track")?)?),
        "cloud.audioUrl" => to_json(cloud(&mut a)?.audio_url(&a.get("track")?)),
        "cloud.diagnose" => to_json(cloud(&mut a)?.diagnose(host()?, &a.get("track")?)),
        "cloud.prefetch" => {
            cloud(&mut a)?.prefetch(host()?, &a.get("track")?);
            Ok(Value::Null)
        }

        "equalizer.bandLabels" => to_json(equalizer::BAND_LABELS),
        "equalizer.presets" => Ok(equalizer::PRESETS.iter().map(|(n, g)| (n.to_string(), json!(g))).collect()),
        _ => Err(Error(format!("There is no {name}"))),
    }
}

fn own_lyrics(a: &mut Args) -> Result<CustomLyrics> {
    CustomLyrics::open(a.get::<String>("folder")?).map_err(disk)
}

fn cloud(a: &mut Args) -> Result<Cloud> {
    Cloud::new(&a.get::<String>("address")?, &a.get::<String>("token")?)
        .ok_or_else(|| Error::new("That address doesn't look right."))
}

/// Changes the library and answers with the part that changed. When the file couldn't be
/// written, `unsaved` says why; the change itself still counts until the app closes.
pub fn library(lib: &mut Library, name: &str, mut a: Args) -> Result<Value> {
    let saved = match name {
        "all" => {
            return Ok(json!({
                "favorites": lib.favorites(), "history": lib.history(),
                "playlists": lib.playlists(), "wave": lib.wave(),
            }))
        }
        "toggleFavorite" => lib.toggle_favorite(&a.get("track")?),
        "recordPlay" => lib.record_play(&a.get("track")?),
        "clearHistory" => lib.clear_history(),
        "setWave" => lib.set_wave(a.get("tracks")?),
        "createPlaylist" => lib.create_playlist(&a.get::<String>("name")?, a.get("tracks")?).map(drop),
        "deletePlaylist" => lib.delete_playlist(&a.get::<String>("id")?),
        "renamePlaylist" | "addToPlaylist" | "removeFromPlaylist" | "moveInPlaylist" => {
            let id: String = a.get("id")?;
            let saved = match name {
                "renamePlaylist" => lib.rename_playlist(&id, &a.get::<String>("name")?),
                "addToPlaylist" => lib.add_to_playlist(&id, &a.get("track")?).map(drop),
                "removeFromPlaylist" => lib.remove_from_playlist(&id, a.get("index")?),
                _ => lib.move_in_playlist(&id, a.get("from")?, a.get("to")?),
            };
            return Ok(json!({ "playlist": lib.playlist(&id), "unsaved": why(saved) }));
        }
        _ => return Err(Error(format!("There is no {name}"))),
    };
    let unsaved = why(saved);
    Ok(match name {
        "toggleFavorite" => json!({ "favorites": lib.favorites(), "unsaved": unsaved }),
        "setWave" => json!({ "wave": lib.wave(), "unsaved": unsaved }),
        "createPlaylist" => json!({ "playlist": lib.playlists().first(), "unsaved": unsaved }),
        "deletePlaylist" => json!({ "unsaved": unsaved }),
        _ => json!({ "history": lib.history(), "unsaved": unsaved }),
    })
}

fn why(saved: std::io::Result<()>) -> Option<String> {
    saved.err().map(|e| e.to_string())
}
