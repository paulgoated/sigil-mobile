use sigil_core::http::{Http, Request, Response};
use sigil_core::importer::{self, Wanted};
use sigil_core::library::{Edit, Library};
use sigil_core::models::{Source, Track};
use sigil_core::{cloud::Cloud, lyrics, translator, wave, Error, Result};
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

fn wanted(title: &str, artist: &str, seconds: Option<f64>) -> Wanted {
    Wanted { title: title.into(), artist: artist.into(), seconds }
}

fn track(source: Source, id: &str) -> Track {
    Track {
        id: id.into(), source, title: format!("Song {id}"), artist: "Artist".into(),
        album: None, duration: None, artwork: None, format: None,
    }
}

fn folder() -> PathBuf {
    let dir = std::env::temp_dir().join(format!("sigil-{}", uuid::Uuid::new_v4()));
    std::fs::create_dir_all(&dir).unwrap();
    dir
}

/// Answers from a list of address → page.
#[derive(Default)]
struct Pages {
    pages: HashMap<&'static str, String>,
    asked: Mutex<Vec<Request>>,
}

impl Pages {
    fn new(pages: &[(&'static str, &str)]) -> Self {
        Pages { pages: pages.iter().map(|(k, v)| (*k, v.to_string())).collect(), ..Default::default() }
    }
}

impl Http for Pages {
    fn send(&self, r: &Request) -> Result<Response> {
        self.asked.lock().unwrap().push(r.clone());
        let (code, body) = self.pages.get(r.url.as_str()).map_or((404, ""), |b| (200, b));
        Ok(Response { code, url: r.url.clone(), body: body.into() })
    }
}

// ── importer ──

#[test]
fn reads_csv_exports() {
    let csv = "\u{FEFF}\"Track URI\",\"Track Name\",\"Album Name\",\"Artist Name(s)\",\"Track Duration (ms)\"\r\n\
        \"spotify:track:1\",\"Hello, \"\"World\"\"\",\"A\",\"One;Two\",\"201500\"\r\n\
        \"spotify:track:2\",\"Second\",\"B\",\"Three\",\"\"\r\n";
    assert_eq!(
        importer::parse_list(csv),
        [wanted("Hello, \"World\"", "One,Two", Some(201.5)), wanted("Second", "Three", None)]
    );
}

#[test]
fn reads_long_csv() {
    let rows: String = (1..=1500).map(|i| format!("Song {i},Artist {i}\n")).collect();
    assert_eq!(importer::parse_list(&format!("Track name,Artist name\n{rows}")).len(), 1500);
}

#[test]
fn reads_plain_lists() {
    assert_eq!(
        importer::parse_list("1. Artist - Title\n\n- Hello, goodbye\nA – B - C"),
        [wanted("Title", "Artist", None), wanted("Hello, goodbye", "", None), wanted("B - C", "A", None)]
    );
}

#[test]
fn reads_spotify() {
    let page = r#"<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":
        {"name":"Mix","trackList":[{"title":"One","subtitle":"A,\u00a0B","duration":1500},{"subtitle":"no title"}]}}}}}}</script>"#;
    let http = Pages::new(&[("https://open.spotify.com/embed/playlist/abc", page)]);
    let got = importer::read(&http, " https://open.spotify.com/intl-id/playlist/abc?si=1 ").unwrap();
    assert_eq!(got, ("Mix".into(), vec![wanted("One", "A, B", Some(1.5))]));
}

#[test]
fn reads_every_deezer_page() {
    let http = Pages::new(&[
        ("https://api.deezer.com/playlist/7", r#"{"title":"D"}"#),
        ("https://api.deezer.com/playlist/7/tracks?limit=200",
            r#"{"data":[{"title":"One","artist":{"name":"A"},"duration":"60"}],"next":"https://api.deezer.com/more"}"#),
        ("https://api.deezer.com/more", r#"{"data":[{"title":"Two","duration":61}]}"#),
    ]);
    let got = importer::read(&http, "https://www.deezer.com/en/playlist/7").unwrap();
    assert_eq!(got, ("D".into(), vec![wanted("One", "A", Some(60.0)), wanted("Two", "", Some(61.0))]));
}

#[test]
fn reads_apple_in_page_order() {
    let url = "https://music.apple.com/id/playlist/x/pl.1";
    let http = Pages::new(&[(url, r#"<meta property="og:title" content="R&amp;B by Someone"><script type="application/json">
        {"z":{"title":"One","artistName":"A","duration":2000},"a":[{"title":"Two","artistName":"B"},{"title":"One","artistName":"A"}]}</script>"#)]);
    let got = importer::read(&http, url).unwrap();
    assert_eq!(got, ("R&B".into(), vec![wanted("One", "A", Some(2.0)), wanted("Two", "B", None)]));
}

#[test]
fn explains_links_it_cannot_read() {
    let http = Pages::new(&[("https://example.com/", "")]);
    assert!(importer::read(&http, "https://example.com/").unwrap_err().0.contains("can't read that link"));
    assert!(importer::read(&http, "https://spotify.link/gone").unwrap_err().0.contains("wasn't found"));
}

#[test]
fn finds_the_best_match_and_keeps_the_order() {
    let named = |id: &str, title: &str, duration| Track {
        title: title.into(), duration: Some(duration), ..track(Source::Ytm, id)
    };
    let search = |query: &str, source: Source| match (query, source) {
        ("Artist One", Source::Ytm) => Ok(vec![
            named("live", "One (Live)", 300.0), named("cover", "Other", 100.0), named("right", "One", 101.0),
        ]),
        ("Two", Source::Yt) => Ok(vec![track(Source::Yt, "first"), track(Source::Yt, "second")]),
        ("Broken", _) => Err(Error::new("no")),
        _ => Ok(vec![]),
    };
    let steps = Mutex::new(vec![]);
    let list = [wanted("One", "Artist, Guest", Some(100.0)), wanted("Broken", "", None),
        wanted("Two", "", None), wanted("One", "Artist", Some(100.0))];
    let got = importer::find_all(&search, &list, &|done, total| steps.lock().unwrap().push((done, total)));
    assert_eq!(got.iter().map(|t| t.id.as_str()).collect::<Vec<_>>(), ["right", "first"]);
    let mut steps = steps.into_inner().unwrap();
    steps.sort();
    assert_eq!(steps, [(1, 4), (2, 4), (3, 4), (4, 4)]);
}

// ── library ──

#[test]
fn library_survives_a_restart() {
    let file = folder().join("library.json");
    let (a, b) = (track(Source::Ytm, "a"), track(Source::Yt, "a"));
    let mut lib = Library::open(&file);
    lib.toggle_favorite(&a);
    for t in [&a, &b, &a] {
        lib.record_play(t);
    }
    let id = lib.create_playlist("  ", vec![a.clone(), a.clone()]).id.clone();
    assert_eq!(lib.add_to_playlist(&id, &b), Edit { put: Some(1), ..Default::default() });
    assert_eq!(lib.add_to_playlist(&id, &b), Edit::default());
    assert_eq!(lib.move_in_playlist(&id, 1, 0), Edit { out: vec![1], put: Some(0), keep: None });
    assert_eq!(lib.move_in_playlist(&id, 0, 9), Edit::default());
    lib.flush().unwrap();

    let lib = Library::open(&file);
    assert_eq!(songs(lib.favorites()), [&a]);
    assert_eq!(songs(lib.history()), [&a, &b]);
    let p = lib.playlist(&id).unwrap();
    assert_eq!((p.name.as_str(), songs(&p.tracks)), ("New playlist", vec![&b, &a]));
}

fn songs(list: &[Arc<Track>]) -> Vec<&Track> {
    list.iter().map(|t| &**t).collect()
}

/// Changes arrive in the file by themselves within a second and a bit, many of them in one go.
#[test]
fn saves_by_itself() {
    let dir = folder();
    let file = dir.join("library.json");
    let mut lib = Library::open(&file);
    let start = Instant::now();
    let mut writes = Vec::new();
    // Changes all the time: it may not wait for a quiet moment forever.
    for i in 0.. {
        lib.record_play(&track(Source::Yt, &i.to_string()));
        std::thread::sleep(Duration::from_millis(20));
        let now = std::fs::read(&file).unwrap_or_default();
        if writes.last() != Some(&now) && !now.is_empty() {
            writes.push(now);
        }
        if start.elapsed() > Duration::from_millis(1500) {
            break;
        }
    }
    assert_eq!(writes.len(), 1, "written once in a second and a half");
    // The last one waits for a quiet moment.
    std::thread::sleep(Duration::from_millis(700));
    assert_eq!(songs(Library::open(&file).history()), songs(lib.history()));
}

#[test]
fn closing_writes_what_is_left_and_a_full_disk_is_told() {
    let file = folder().join("library.json");
    let a = track(Source::Ytm, "a");
    let mut lib = Library::open(&file);
    lib.toggle_favorite(&a);
    drop(lib);
    assert_eq!(songs(Library::open(&file).favorites()), [&a]);

    let gone = folder().join("gone").join("library.json");
    let mut lib = Library::open(&gone);
    lib.toggle_favorite(&a);
    assert!(lib.flush().is_err());
    assert_eq!(songs(lib.favorites()), [&a]);
    // The next save has everything again.
    std::fs::create_dir_all(gone.parent().unwrap()).unwrap();
    lib.record_play(&a);
    lib.flush().unwrap();
    assert_eq!(songs(Library::open(&gone).favorites()), [&a]);
}

#[test]
fn tells_what_changed() {
    let mut lib = Library::open(folder().join("library.json"));
    let t: Vec<Track> = (0..201).map(|i| track(Source::Yt, &i.to_string())).collect();
    for t in &t[..200] {
        lib.record_play(t);
    }
    // One song more than it keeps: the oldest goes.
    assert_eq!(lib.record_play(&t[200]), Edit { out: vec![], put: Some(0), keep: Some(200) });
    assert_eq!((lib.history().len(), &lib.history()[199].id), (200, &t[1].id));
    assert_eq!(lib.record_play(&t[100]).out, [100]);
    assert_eq!(lib.toggle_favorite(&t[0]), Edit { put: Some(0), ..Default::default() });
    assert_eq!(lib.toggle_favorite(&t[0]), Edit { out: vec![0], ..Default::default() });
    assert_eq!(lib.add_to_playlist("gone", &t[0]), Edit::default());
}

#[test]
fn opens_files_from_the_kotlin_app() {
    let file = folder().join("library.json");
    std::fs::write(&file, r#"{"favorites":[{"id":"x","source":"ytm","title":"T","artist":"A","duration":201.0}],
        "playlists":[{"id":"p","name":"P","created":5}]}"#).unwrap();
    let lib = Library::open(&file);
    assert_eq!(lib.favorites()[0].duration, Some(201.0));
    assert_eq!((lib.playlists()[0].created, lib.playlists()[0].tracks.len()), (5, 0));
}

#[test]
fn skips_only_the_songs_it_does_not_know() {
    let file = folder().join("library.json");
    std::fs::write(&file, r#"{"favorites":[{"id":"x","source":"tape","title":"T","artist":"A"},
        {"id":"12","source":"local","title":"T","artist":"A"},{"id":"C:\\a.mp3","source":"local","title":"T","artist":"A"},
        {"id":"content://a/tree/b","source":"local","title":"T","artist":"A"}],
        "playlists":[{"id":"p","tracks":[{"id":"y","source":"sc","title":"T","artist":"A"}]}]}"#).unwrap();
    let lib = Library::open(&file);
    assert_eq!(lib.favorites().iter().map(|t| t.id.as_str()).collect::<Vec<_>>(), ["12", "content://a/tree/b"]);
    assert_eq!((lib.playlists()[0].name.as_str(), lib.playlists()[0].tracks.len()), ("Playlist", 1));
}

// ── lyrics ──

#[test]
fn reads_lrc() {
    let got = lyrics::parse_lrc("[ti:x]\r\n[00:10.50][00:01:25] Again \r\n[01:00]\r\n");
    let got: Vec<_> = got.iter().map(|l| (l.index, l.time.unwrap(), l.text.as_str())).collect();
    assert_eq!(got, [(0, 1.25, "Again"), (1, 10.5, "Again"), (2, 60.0, "♪")]);
    assert_eq!(lyrics::to_lrc(&lyrics::parse_lrc("[00:59.999]a\n[01:02.03]b")), "[01:00.00] a\n[01:02.03] b");
    assert_eq!(lyrics::parse_any("a\n\nb").len(), 3);
}

#[test]
fn prefers_synced_lyrics_of_the_right_length() {
    let http = Pages::new(&[("https://lrclib.net/api/search?track_name=Song&artist_name=Someone",
        r#"[{"duration":100,"plainLyrics":"plain"},{"duration":200,"syncedLyrics":"[00:01]far"},
            {"duration":101,"syncedLyrics":"[00:01]near"},{"duration":100,"syncedLyrics":"[00:01]none","instrumental":true}]"#)]);
    let song = Track {
        title: "Someone - Song (Official Video)".into(), artist: "Someone - Topic".into(),
        duration: Some(100.0), ..track(Source::Yt, "a")
    };
    assert_eq!(lyrics::fetch(&http, &song).unwrap()[0].text, "near");
}

#[test]
fn keeps_your_own_lyrics() {
    let own = lyrics::CustomLyrics::open(folder()).unwrap();
    let song = track(Source::Ytm, "a");
    own.save(&song, " hi \n").unwrap();
    assert_eq!(own.get(&song).unwrap(), "hi\n");
    own.save(&song, " ").unwrap();
    own.save(&song, " ").unwrap();
    assert!(!own.has(&song));
}

#[test]
fn translates_line_by_line() {
    let url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=id&dt=t";
    let lines = ["one".to_string(), "two & three".to_string()];
    let http = Pages::new(&[(url, r#"[[["satu\n","one\n"],["dua ","two"]],null]"#)]);
    assert_eq!(translator::translate(&http, &lines, "id").unwrap(), ["satu", "dua"]);
    assert_eq!(http.asked.lock().unwrap()[0].body.as_deref(), Some("q=one%0Atwo+%26+three"));
    let http = Pages::new(&[(url, r#"[[["satu"]]]"#)]);
    assert_eq!(translator::translate(&http, &lines, "id"), None);
}

// ── the rest ──

#[test]
fn wave_mixes_and_leaves_out_recent_songs() {
    let t = |id| track(Source::Ytm, id);
    let history = [t("a"), track(Source::Sc, "s"), t("b"), t("c"), t("d")];
    let seeds = wave::seeds(&history, &[t("a"), t("e"), t("f")]);
    assert_eq!(seeds, [t("a"), t("b"), t("c"), t("e")]);
    let mixed = wave::mix(&[vec![t("1"), t("a"), t("3")], vec![t("2"), t("1")]], &history);
    assert_eq!(mixed, [t("1"), t("2"), t("3")]);
}

#[test]
fn builds_server_addresses() {
    assert!(Cloud::new("1.2.3.4:8787", " ").is_none() && Cloud::new("ftp://x", "t").is_none());
    let song = track(Source::Ytm, "a");
    for (address, base) in [("1.2.3.4:8787/", "http://1.2.3.4:8787"), ("https://x.id/sigil", "https://x.id/sigil")] {
        assert_eq!(Cloud::new(address, " t&k ").unwrap().audio_url(&song), format!("{base}/api/audio/ytm/a.m4a?token=t%26k"));
    }
}
