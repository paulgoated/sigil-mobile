use crate::http::{Http, Request};
use crate::models::Track;
use crate::text::{lines, re};
use serde::{Deserialize, Serialize};
use sha1::{Digest, Sha1};
use std::io;
use std::path::PathBuf;

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct LyricLine {
    pub index: usize,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub time: Option<f64>,
    pub text: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Found {
    duration: Option<f64>,
    synced_lyrics: Option<String>,
    plain_lyrics: Option<String>,
    instrumental: Option<bool>,
}

/// Lyrics from LRCLIB (lrclib.net), synced ones first.
pub fn fetch(http: &dyn Http, track: &Track) -> Option<Vec<LyricLine>> {
    let title = clean_title(&track.title);
    let artist = clean_artist(&track.artist);
    let mut found = search(http, &[("track_name", &title), ("artist_name", &artist)]);
    if found.is_empty() {
        found = search(http, &[("q", &format!("{artist} {title}"))]);
    }
    let target = track.duration.unwrap_or(0.0);
    let off = |r: &Found| if target > 0.0 { (r.duration.unwrap_or(0.0) - target).abs() } else { 0.0 };
    let best = found.into_iter()
        .filter(|r| r.instrumental != Some(true) && (r.synced_lyrics.is_some() || r.plain_lyrics.is_some()))
        .min_by(|a, b| {
            a.synced_lyrics.is_none().cmp(&b.synced_lyrics.is_none()).then(off(a).total_cmp(&off(b)))
        })?;
    match best.synced_lyrics.filter(|s| !s.trim().is_empty()) {
        Some(synced) => Some(parse_lrc(&synced)),
        None => best.plain_lyrics.map(|p| plain(&p)),
    }
}

fn search(http: &dyn Http, query: &[(&str, &str)]) -> Vec<Found> {
    let url = url::Url::parse_with_params("https://lrclib.net/api/search", query).unwrap();
    let request = Request::get(url)
        .header("User-Agent", "Sigil Android (https://github.com/paulgoated/sigil-mobile)");
    match http.send(&request) {
        Ok(r) if r.ok() => serde_json::from_str(&r.body).unwrap_or_default(),
        _ => Vec::new(),
    }
}

fn plain(text: &str) -> Vec<LyricLine> {
    lines(text).into_iter().enumerate()
        .map(|(index, s)| LyricLine { index, time: None, text: s.into() })
        .collect()
}

/// LRC with timestamps, or plain lines without them.
pub fn parse_any(text: &str) -> Vec<LyricLine> {
    let timed = parse_lrc(text);
    if timed.is_empty() { plain(text) } else { timed }
}

pub fn parse_lrc(text: &str) -> Vec<LyricLine> {
    let stamp = re!(r"\[([0-9]{1,2}):([0-9]{2}(?:[.:][0-9]{1,3})?)\]");
    let mut out: Vec<(f64, &str)> = Vec::new();
    for raw in lines(text) {
        let Some(last) = stamp.find_iter(raw).last() else { continue };
        let body = raw[last.end()..].trim();
        for m in stamp.captures_iter(raw) {
            let min: f64 = m[1].parse().unwrap_or(0.0);
            let sec: f64 = m[2].replace(':', ".").parse().unwrap_or(0.0);
            out.push((min * 60.0 + sec, body));
        }
    }
    out.sort_by(|a, b| a.0.total_cmp(&b.0));
    out.into_iter().enumerate()
        .map(|(index, (t, s))| LyricLine {
            index,
            time: Some(t),
            text: if s.is_empty() { "♪" } else { s }.into(),
        })
        .collect()
}

/// Builds LRC text from timed lines.
pub fn to_lrc(lines: &[LyricLine]) -> String {
    let line = |l: &LyricLine| match l.time {
        None => l.text.clone(),
        Some(t) => {
            // Rounded first, so 59.999 becomes 01:00.00 and not 00:60.00.
            let hundredths = (t * 100.0).round() as i64;
            format!("[{:02}:{:02}.{:02}] {}", hundredths / 6000, hundredths / 100 % 60, hundredths % 100, l.text)
        }
    };
    lines.iter().map(line).collect::<Vec<_>>().join("\n")
}

pub fn clean_title(s: &str) -> String {
    let t = re!(r"(?i)\s*[(\[][^)\]]*(official|video|audio|lyric|visualizer|mv|hd|4k|remaster)[^)\]]*[)\]]")
        .replace_all(s, "");
    t.split_once(" - ").map_or(&*t, |(_, title)| title).trim().into()
}

pub fn clean_artist(s: &str) -> String {
    let a = re!(r"(?i)(VEVO|\s*-\s*Topic|\s*Official)$").replace(s, "");
    a.split(',').next().unwrap_or("").trim().into()
}

/// Lyrics you typed or synced yourself, one .lrc file per song. They win over LRCLIB.
pub struct CustomLyrics {
    dir: PathBuf,
}

impl CustomLyrics {
    pub fn open(dir: impl Into<PathBuf>) -> io::Result<Self> {
        let dir = dir.into();
        std::fs::create_dir_all(&dir)?;
        Ok(CustomLyrics { dir })
    }

    fn file(&self, track: &Track) -> PathBuf {
        let hash: String = Sha1::digest(track.key()).iter().map(|b| format!("{b:02x}")).collect();
        self.dir.join(hash + ".lrc")
    }

    pub fn get(&self, track: &Track) -> Option<String> {
        std::fs::read_to_string(self.file(track)).ok()
    }

    pub fn has(&self, track: &Track) -> bool {
        self.file(track).exists()
    }

    /// Blank text removes the song's lyrics.
    pub fn save(&self, track: &Track, text: &str) -> io::Result<()> {
        let file = self.file(track);
        if !text.trim().is_empty() {
            return std::fs::write(file, format!("{}\n", text.trim()));
        }
        match std::fs::remove_file(file) {
            Err(e) if e.kind() != io::ErrorKind::NotFound => Err(e),
            _ => Ok(()),
        }
    }
}
