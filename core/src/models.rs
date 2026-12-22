use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use std::time::{SystemTime, UNIX_EPOCH};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Source {
    Ytm,
    Yt,
    Sc,
    Local,
}

impl Source {
    /// The sources you can search.
    pub const SEARCHABLE: [Source; 3] = [Source::Ytm, Source::Yt, Source::Sc];

    pub fn label(self) -> &'static str {
        match self {
            Source::Ytm => "YT Music",
            Source::Yt => "YouTube",
            Source::Sc => "SoundCloud",
            Source::Local => "On this phone",
        }
    }

    pub fn wire(self) -> &'static str {
        match self {
            Source::Ytm => "ytm",
            Source::Yt => "yt",
            Source::Sc => "sc",
            Source::Local => "local",
        }
    }

    pub fn from_wire(s: &str) -> Option<Source> {
        [Source::Ytm, Source::Yt, Source::Sc, Source::Local].into_iter().find(|x| x.wire() == s)
    }
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct Track {
    pub id: String,
    pub source: Source,
    pub title: String,
    pub artist: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub album: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub duration: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub artwork: Option<String>,
    /// File type for songs on the phone (FLAC, MP3…).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub format: Option<String>,
}

impl Track {
    /// Unique across sources; `id` alone can collide between YouTube and YT Music.
    pub fn key(&self) -> String {
        format!("{}:{}", self.source.wire(), self.id)
    }

    /// YouTube ids can seed the YT Music radio used for autoplay.
    pub fn supports_radio(&self) -> bool {
        matches!(self.source, Source::Yt | Source::Ytm)
    }

    pub fn is_streaming(&self) -> bool {
        self.source != Source::Local
    }
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct Playlist {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub tracks: Vec<Track>,
    #[serde(default = "now_millis")]
    pub created: i64,
}

/// Keeps the first of each song.
pub fn distinct(tracks: impl IntoIterator<Item = Track>) -> Vec<Track> {
    let mut seen = HashSet::new();
    tracks.into_iter().filter(|t| seen.insert(t.key())).collect()
}

pub fn now_millis() -> i64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_millis() as i64)
}

pub fn format_clock(seconds: Option<f64>) -> String {
    match seconds {
        Some(s) if s >= 0.0 => {
            let s = s as i64;
            if s >= 3600 {
                format!("{}:{:02}:{:02}", s / 3600, s % 3600 / 60, s % 60)
            } else {
                format!("{}:{:02}", s / 60, s % 60)
            }
        }
        _ => "--:--".into(),
    }
}
