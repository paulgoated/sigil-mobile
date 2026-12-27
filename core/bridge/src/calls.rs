//! What Kotlin can call, by name. Arguments and answers are JSON.

use serde::de::DeserializeOwned;
use serde::Serialize;
use serde_json::json;
use serde_json::value::RawValue;
use sigil_core::cloud::Cloud;
use sigil_core::http::Http;
use sigil_core::library::{Edit, Library};
use sigil_core::lyrics::{self, CustomLyrics, LyricLine};
use sigil_core::models::{Source, Track};
use sigil_core::{equalizer, importer, translator, wave, Error, Result};
use std::collections::HashMap;

/// What the app does for the core.
pub trait Host: Http {
    /// Searches on the phone. Called from several threads at once.
    fn search(&self, query: &str, source: Source) -> Result<Vec<Track>>;
    fn progress(&self, done: usize, total: usize);
}

/// Each argument is read straight into what it has to be.
#[derive(serde::Deserialize)]
pub struct Args<'a>(#[serde(borrow)] HashMap<&'a str, &'a RawValue>);

impl Args<'_> {
    fn get<T: DeserializeOwned>(&self, name: &str) -> Result<T> {
        serde_json::from_str(self.0.get(name).map_or("null", |v| v.get())).map_err(|e| Error(format!("Bad argument {name}: {e}")))
    }
}

fn to_json(value: impl Serialize) -> Result<String> {
    serde_json::to_string(&value).map_err(|e| Error(e.to_string()))
}

fn disk(e: std::io::Error) -> Error {
    Error(format!("Couldn't save to the phone: {e}"))
}

/// Answers in JSON.
pub fn call(name: &str, a: Args, host: Option<&dyn Host>) -> Result<String> {
    let host = || host.ok_or_else(|| Error(format!("{name} needs a host")));
    match name {
        "importer.service" => to_json(importer::service(&a.get::<String>("link")?)),
        "importer.parseList" => to_json(importer::parse_list(&a.get::<String>("text")?)),
        "importer.read" => {
            let (name, songs) = importer::read(host()?, &a.get::<String>("link")?)?;
            to_json(json!({ "name": name, "songs": songs }))
        }
        "importer.match" => {
            let host = host()?;
            let wanted: Vec<importer::Wanted> = a.get("wanted")?;
            to_json(importer::find_all(&|q, s| host.search(q, s), &wanted, &|done, total| host.progress(done, total)))
        }

        "lyrics.fetch" => to_json(lyrics::fetch(host()?, &a.get("track")?)),
        "lyrics.parse" => to_json(lyrics::parse_any(&a.get::<String>("text")?)),
        "lyrics.toLrc" => to_json(lyrics::to_lrc(&a.get::<Vec<LyricLine>>("lines")?)),
        "ownLyrics.get" => to_json(own_lyrics(&a)?.get(&a.get("track")?)),
        "ownLyrics.has" => to_json(own_lyrics(&a)?.has(&a.get("track")?)),
        "ownLyrics.save" => {
            own_lyrics(&a)?.save(&a.get("track")?, &a.get::<String>("text")?).map_err(disk)?;
            to_json(())
        }
        "translator.languages" => to_json(translator::LANGUAGES),
        "translator.translate" => {
            to_json(translator::translate(host()?, &a.get::<Vec<String>>("lines")?, &a.get::<String>("target")?))
        }

        "wave.seeds" => to_json(wave::seeds(&a.get::<Vec<Track>>("history")?, &a.get::<Vec<Track>>("liked")?)),
        "wave.mix" => to_json(wave::mix(&a.get::<Vec<Vec<Track>>>("lists")?, &a.get::<Vec<Track>>("history")?)),

        "cloud.health" => to_json(cloud(&a)?.health(host()?)?),
        "cloud.search" => to_json(cloud(&a)?.search(host()?, &a.get::<String>("query")?, a.get("source")?)?),
        "cloud.related" => to_json(cloud(&a)?.related(host()?, &a.get("track")?)?),
        "cloud.audioUrl" => to_json(cloud(&a)?.audio_url(&a.get("track")?)),
        "cloud.diagnose" => to_json(cloud(&a)?.diagnose(host()?, &a.get("track")?)),
        "cloud.prefetch" => {
            cloud(&a)?.prefetch(host()?, &a.get("track")?);
            to_json(())
        }

        "equalizer.bandLabels" => to_json(equalizer::BAND_LABELS),
        "equalizer.presets" => {
            to_json(equalizer::PRESETS.iter().map(|(n, g)| (n.to_string(), json!(g))).collect::<serde_json::Value>())
        }
        _ => Err(Error(format!("There is no {name}"))),
    }
}

fn own_lyrics(a: &Args) -> Result<CustomLyrics> {
    CustomLyrics::open(a.get::<String>("folder")?).map_err(disk)
}

fn cloud(a: &Args) -> Result<Cloud> {
    Cloud::new(&a.get::<String>("address")?, &a.get::<String>("token")?)
        .ok_or_else(|| Error::new("That address doesn't look right."))
}

/// Changes the library and answers with what changed. When the file couldn't be written lately,
/// `unsaved` says why; the changes still count until the app closes.
pub fn library(lib: &mut Library, name: &str, a: Args) -> Result<String> {
    #[derive(Default, Serialize)]
    struct Changed<'a> {
        #[serde(skip_serializing_if = "Option::is_none")]
        edit: Option<Edit>,
        #[serde(skip_serializing_if = "Option::is_none")]
        name: Option<String>,
        #[serde(skip_serializing_if = "Option::is_none")]
        playlist: Option<&'a sigil_core::library::Playlist>,
        #[serde(skip_serializing_if = "Option::is_none")]
        unsaved: Option<String>,
    }
    let id = || a.get::<String>("id");
    let mut changed = Changed { unsaved: lib.trouble(), ..Default::default() };
    match name {
        "all" => return lib.to_json().map_err(|e| Error(e.to_string())),
        "flush" => changed.unsaved = lib.flush().err().map(|e| e.to_string()),
        "toggleFavorite" => changed.edit = Some(lib.toggle_favorite(&a.get("track")?)),
        "recordPlay" => changed.edit = Some(lib.record_play(&a.get("track")?)),
        "clearHistory" => lib.clear_history(),
        "setWave" => lib.set_wave(a.get("tracks")?),
        "createPlaylist" => changed.playlist = Some(lib.create_playlist(&a.get::<String>("name")?, a.get("tracks")?)),
        "deletePlaylist" => lib.delete_playlist(&id()?),
        "renamePlaylist" => changed.name = lib.rename_playlist(&id()?, &a.get::<String>("name")?),
        "addToPlaylist" => changed.edit = Some(lib.add_to_playlist(&id()?, &a.get("track")?)),
        "removeFromPlaylist" => changed.edit = Some(lib.remove_from_playlist(&id()?, a.get("index")?)),
        "moveInPlaylist" => changed.edit = Some(lib.move_in_playlist(&id()?, a.get("from")?, a.get("to")?)),
        _ => return Err(Error(format!("There is no {name}"))),
    }
    to_json(changed)
}
