//! Playlists from services Sigil can't stream from (Spotify, Deezer, Apple Music, or a pasted
//! list): read the song names, then find each song on YT Music.

use crate::http::{Http, Request};
use crate::models::{distinct, Source, Track};
use crate::text::{lines, re};
use crate::{Error, Result};
use regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::HashSet;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::Mutex;

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct Wanted {
    pub title: String,
    pub artist: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub seconds: Option<f64>,
}

/// Each song costs a search, so very long lists stop here.
pub const MAX_SONGS: usize = 2000;

/// Spotify's public page lists only this many songs of a playlist.
pub const SPOTIFY_PAGE: usize = 100;

const SEARCHES_AT_ONCE: usize = 4;
const USER_AGENT: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36";

fn spotify() -> &'static Regex {
    re!(r"open\.spotify\.com/(?:intl-[a-z-]+/)?(?:embed/)?(playlist|album|track)/([A-Za-z0-9]+)")
}

fn deezer() -> &'static Regex {
    re!(r"deezer\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?(playlist|album|track)/([0-9]+)")
}

fn apple() -> &'static Regex {
    re!(r"music\.apple\.com/[^\s]*/(playlist|album)/")
}

/// Which service a link belongs to, or None if it's not one we read here.
pub fn service(link: &str) -> Option<&'static str> {
    let l = link.to_lowercase();
    let has = |names: &[&str]| names.iter().any(|n| l.contains(n));
    if has(&["spotify.com", "spotify.link", "spoti.fi"]) {
        Some("Spotify")
    } else if has(&["deezer.com", "deezer.page.link", "link.deezer"]) {
        Some("Deezer")
    } else if has(&["music.apple.com"]) {
        Some("Apple Music")
    } else {
        None
    }
}

/// Reads the playlist's name and song list.
pub fn read(http: &dyn Http, link: &str) -> Result<(String, Vec<Wanted>)> {
    let url = expand(http, link.trim())?;
    if let Some(m) = spotify().captures(&url) {
        read_spotify(http, &m[1], &m[2])
    } else if let Some(m) = deezer().captures(&url) {
        read_deezer(http, &m[1], &m[2])
    } else if apple().is_match(&url) {
        read_apple(http, &url)
    } else {
        Err(Error::new("Sigil can't read that link. Try a public playlist or album link."))
    }
}

/// A CSV playlist export, or "Artist - Title" (or anything searchable), one per line.
pub fn parse_list(text: &str) -> Vec<Wanted> {
    if let Some(songs) = parse_csv(text) {
        return songs;
    }
    lines(text).into_iter()
        .map(|l| {
            let l = l.trim();
            let l = l.strip_prefix('-').unwrap_or(l);
            let l = l.strip_prefix('•').unwrap_or(l).trim();
            re!(r"^[0-9]+[.)]\s*").replace(l, "").into_owned()
        })
        .filter(|l| l.chars().count() > 1)
        .map(|l| match re!(" [-–—] ").find(&l) {
            Some(dash) => Wanted {
                title: l[dash.end()..].trim().into(),
                artist: l[..dash.start()].trim().into(),
                seconds: None,
            },
            None => Wanted { title: l, artist: String::new(), seconds: None },
        })
        .collect()
}

/// Reads CSV exports by their column names, or None when the text isn't one.
fn parse_csv(text: &str) -> Option<Vec<Wanted>> {
    let rows = csv_rows(text.strip_prefix('\u{FEFF}').unwrap_or(text));
    let head: Vec<String> = rows.first()?.iter().map(|h| h.trim().to_lowercase()).collect();
    let column = |names: &[&str]| head.iter().position(|h| names.contains(&h.as_str()));
    let title = column(&["track name", "title", "song", "song name", "name"])?;
    let artist = column(&["artist name(s)", "artist name", "artist names", "artist", "artists"])?;
    let millis = column(&["track duration (ms)", "duration (ms)"]);
    Some(rows[1..].iter().filter_map(|r| {
        let name = r.get(title)?.trim();
        (!name.is_empty()).then(|| Wanted {
            title: name.into(),
            artist: r.get(artist).map_or("", |a| a).replace(';', ",").trim().into(),
            seconds: millis.and_then(|m| r.get(m)?.trim().parse::<f64>().ok()).map(|ms| ms / 1000.0),
        })
    }).collect())
}

/// Splits CSV text; quoted fields may hold commas, line breaks and doubled quotes.
fn csv_rows(text: &str) -> Vec<Vec<String>> {
    let mut rows = Vec::new();
    let mut row = Vec::new();
    let mut field = String::new();
    let mut quoted = false;
    let mut chars = text.chars().peekable();
    loop {
        let c = chars.next();
        match c {
            Some('"') if quoted && chars.peek() == Some(&'"') => {
                field.push('"');
                chars.next();
            }
            Some('"') if quoted || field.is_empty() => quoted = !quoted,
            Some(c) if quoted => field.push(c),
            Some(',') => row.push(std::mem::take(&mut field)),
            Some('\n') | None => {
                row.push(std::mem::take(&mut field));
                let done = std::mem::take(&mut row);
                if done.iter().any(|f| !f.trim().is_empty()) {
                    rows.push(done);
                }
                if c.is_none() {
                    return rows;
                }
            }
            Some('\r') => {}
            Some(c) => field.push(c),
        }
    }
}

/// Finds each song on YT Music, a few at a time. Songs that can't be found are skipped.
/// `progress` gets (done, total), from any thread.
pub fn find_all(
    search: &(dyn Fn(&str, Source) -> Result<Vec<Track>> + Sync),
    wanted: &[Wanted],
    progress: &(dyn Fn(usize, usize) + Sync),
) -> Vec<Track> {
    let list = &wanted[..wanted.len().min(MAX_SONGS)];
    let next = AtomicUsize::new(0);
    let done = AtomicUsize::new(0);
    let found = Mutex::new(vec![None; list.len()]);
    std::thread::scope(|s| {
        for _ in 0..SEARCHES_AT_ONCE.min(list.len()) {
            s.spawn(|| while let Some((i, w)) = {
                let i = next.fetch_add(1, Ordering::Relaxed);
                list.get(i).map(|w| (i, w))
            } {
                let track = find(search, w).unwrap_or(None);
                found.lock().unwrap()[i] = track;
                progress(done.fetch_add(1, Ordering::Relaxed) + 1, list.len());
            });
        }
    });
    distinct(found.into_inner().unwrap().into_iter().flatten())
}

fn find(search: &(dyn Fn(&str, Source) -> Result<Vec<Track>> + Sync), w: &Wanted) -> Result<Option<Track>> {
    let artist = w.artist.split(',').next().unwrap_or("");
    let query = [artist, &w.title].into_iter().filter(|s| !s.trim().is_empty()).collect::<Vec<_>>().join(" ");
    let mut found = search(&query, Source::Ytm)?;
    found.truncate(6);
    if found.is_empty() {
        found = search(&query, Source::Yt)?;
        found.truncate(4);
    }
    let (title, artist) = (normal(&w.title), normal(artist));
    let score = |t: &Track| {
        let mut score = 0.0;
        let name = normal(&t.title);
        if name == title {
            score += 3.0;
        } else if !title.is_empty() && (name.contains(&title) || title.contains(&name)) {
            score += 2.0;
        }
        if !artist.is_empty() && normal(&t.artist).contains(&artist) {
            score += 2.0;
        }
        if let (Some(want), Some(got)) = (w.seconds, t.duration) {
            score -= ((got - want).abs() / 15.0).min(3.0);
        }
        score
    };
    // On a tie the earlier result wins, and max_by keeps the last one.
    Ok(found.into_iter().rev().max_by(|a, b| score(a).total_cmp(&score(b))))
}

/// A name without case, brackets, "- Remastered" and punctuation.
fn normal(s: &str) -> String {
    let s = s.to_lowercase();
    let s = re!(r"\s*[(\[][^)\]]*[)\]]").replace_all(&s, "");
    let s = re!(r"\s*-\s*(remaster|live|radio edit).*$").replace(&s, "");
    let s = re!(r"[^\p{L}\p{N} ]").replace_all(&s, "");
    s.split_whitespace().collect::<Vec<_>>().join(" ")
}

// ───────────────────────── services ─────────────────────────

/// Short links (spotify.link, deezer.page.link…) → the real address.
fn expand(http: &dyn Http, link: &str) -> Result<String> {
    if [spotify(), deezer(), apple()].iter().any(|r| r.is_match(link)) {
        return Ok(link.into());
    }
    let (url, body) = get(http, link)?;
    for r in [spotify(), deezer()] {
        if let Some(m) = r.find(&url).or_else(|| r.find(&body)) {
            return Ok(format!("https://{}", m.as_str()));
        }
    }
    Ok(url)
}

fn read_spotify(http: &dyn Http, kind: &str, id: &str) -> Result<(String, Vec<Wanted>)> {
    let closed = || Error::new("Spotify didn't share this playlist. Is it public?");
    let (_, html) = get(http, &format!("https://open.spotify.com/embed/{kind}/{id}"))?;
    let json = re!(r#"(?s)<script id="__NEXT_DATA__" type="application/json">(.*?)</script>"#)
        .captures(&html).ok_or_else(closed)?;
    let page = parse(&json[1])?;
    let entity = &page["props"]["pageProps"]["state"]["data"]["entity"];
    if !entity.is_object() {
        return Err(closed());
    }
    let title = entity["title"].as_str();
    let name = entity["name"].as_str().or(title).unwrap_or("Spotify playlist");
    let mut songs: Vec<Wanted> = items(&entity["trackList"])
        .filter_map(|t| Some(Wanted {
            title: t["title"].as_str()?.into(),
            artist: t["subtitle"].as_str().unwrap_or("").replace('\u{A0}', " "),
            seconds: number(&t["duration"]).map(|ms| ms / 1000.0),
        }))
        .collect();
    if let (true, Some(title)) = (songs.is_empty(), title) {
        // a single track link
        let artists: Vec<&str> = items(&entity["artists"]).filter_map(|a| a["name"].as_str()).collect();
        songs.push(Wanted {
            title: title.into(),
            artist: artists.join(", "),
            seconds: number(&entity["duration"]).map(|ms| ms / 1000.0),
        });
    }
    Ok((name.into(), songs))
}

fn read_deezer(http: &dyn Http, kind: &str, id: &str) -> Result<(String, Vec<Wanted>)> {
    let song = |t: &Value| Some(Wanted {
        title: t["title"].as_str()?.into(),
        artist: t["artist"]["name"].as_str().unwrap_or("").into(),
        seconds: number(&t["duration"]),
    });
    let info = parse(&get(http, &format!("https://api.deezer.com/{kind}/{id}"))?.1)?;
    let title = info["title"].as_str();
    if info.get("error").is_some() || (kind == "track" && title.is_none()) {
        return Err(Error::new("Deezer says this playlist isn't available."));
    }
    if kind == "track" {
        return Ok((title.unwrap_or("Deezer").into(), song(&info).into_iter().collect()));
    }
    let mut songs = Vec::new();
    let mut next = Some(format!("https://api.deezer.com/{kind}/{id}/tracks?limit=200"));
    while let Some(url) = next.filter(|_| songs.len() < MAX_SONGS) {
        let page = parse(&get(http, &url)?.1)?;
        songs.extend(items(&page["data"]).filter_map(song));
        next = page["next"].as_str().map(Into::into);
    }
    Ok((title.unwrap_or("Deezer playlist").into(), songs))
}

fn read_apple(http: &dyn Http, url: &str) -> Result<(String, Vec<Wanted>)> {
    let (_, html) = get(http, url)?;
    let name = re!(r#"<meta property="og:title" content="([^"]+)""#).captures(&html).map(|m| {
        let name = unescape(&m[1]);
        let name = name.split(" by ").next().unwrap_or("");
        name.split(" - Apple Music").next().unwrap_or("").to_string()
    });
    let mut songs = Vec::new();
    for script in re!(r#"(?s)<script[^>]*type="application/json"[^>]*>(.*?)</script>"#).captures_iter(&html) {
        if let Ok(data) = serde_json::from_str(&script[1]) {
            walk_apple(&data, &mut songs);
        }
    }
    if songs.is_empty() {
        return Err(Error::new("Apple Music didn't share this playlist. Is it public?"));
    }
    let mut seen = HashSet::new();
    songs.retain(|w| seen.insert((w.title.clone(), w.artist.clone())));
    Ok((name.unwrap_or_else(|| "Apple Music playlist".into()), songs))
}

/// Song entries in Apple's page data are objects with a title and an artistName.
fn walk_apple(v: &Value, out: &mut Vec<Wanted>) {
    match v {
        Value::Object(o) => match (v["title"].as_str(), v["artistName"].as_str()) {
            (Some(title), Some(artist)) => out.push(Wanted {
                title: title.into(),
                artist: artist.into(),
                seconds: number(&v["duration"]).map(|ms| ms / 1000.0),
            }),
            _ => o.values().for_each(|x| walk_apple(x, out)),
        },
        Value::Array(a) => a.iter().for_each(|x| walk_apple(x, out)),
        _ => {}
    }
}

// ───────────────────────── helpers ─────────────────────────

/// The final address and the page.
fn get(http: &dyn Http, url: &str) -> Result<(String, String)> {
    let request = Request::get(url).header("User-Agent", USER_AGENT).header("Accept-Language", "en-US,en;q=0.9");
    let r = http.send(&request)?;
    match r.code {
        200..=299 => Ok((r.url, r.body)),
        404 => Err(Error::new("That playlist wasn't found. Is it public?")),
        code => Err(Error(format!("The service answered {code}. Try again later."))),
    }
}

fn parse(json: &str) -> Result<Value> {
    serde_json::from_str(json).map_err(|_| Error::new("The service's answer couldn't be read. Try again later."))
}

fn items(v: &Value) -> impl Iterator<Item = &Value> {
    v.as_array().into_iter().flatten()
}

/// A number, also when it's written as text.
fn number(v: &Value) -> Option<f64> {
    v.as_f64().or_else(|| v.as_str()?.parse().ok())
}

fn unescape(s: &str) -> String {
    s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'")
}
