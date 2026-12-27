use sigil_core::equalizer::{Equalizer, Settings};
use sigil_core::youtube::{same_file, ChunkedReader, OpenError, Upstream};
use std::cell::RefCell;
use std::io::{self, Cursor, Read};
use std::rc::Rc;
use url::Url;

// ── YouTube sessions that refuse everything past the first megabyte, as seen in December 2026 ──

const MEGABYTE: u64 = 1 << 20;

fn song() -> Vec<u8> {
    (0..4 * MEGABYTE + 1234).map(|i| (i ^ (i >> 8) ^ (i >> 16)) as u8).collect()
}

fn address(session: &str) -> Url {
    Url::parse(&format!("https://r1.googlevideo.com/videoplayback?session={session}")).unwrap()
}

/// Answers like googlevideo. Sessions named "cut…" get 403 past the first megabyte.
struct FakeYouTube {
    song: Vec<u8>,
    requests: Rc<RefCell<Vec<String>>>,
}

impl Upstream for FakeYouTube {
    type Body = Cursor<Vec<u8>>;

    fn open(&mut self, url: &Url, position: u64, length: u64) -> Result<(Self::Body, Option<u64>), OpenError> {
        let session = url.query_pairs().find(|(k, _)| k == "session").unwrap().1.into_owned();
        self.requests.borrow_mut().push(format!("{session}:{}", position / MEGABYTE));
        if session.starts_with("cut") && position >= MEGABYTE {
            return Err(OpenError::Status(403));
        }
        if position >= self.song.len() as u64 {
            return Err(OpenError::Status(416));
        }
        let end = (position + length).min(self.song.len() as u64);
        Ok((Cursor::new(self.song[position as usize..end as usize].to_vec()), Some(length)))
    }
}

type Requests = Rc<RefCell<Vec<String>>>;

fn reader<R: FnMut(&Url) -> io::Result<Option<Url>>>(first: &str, renew: R) -> (ChunkedReader<FakeYouTube, R>, Requests) {
    let requests = Requests::default();
    let youtube = FakeYouTube { song: song(), requests: requests.clone() };
    (ChunkedReader::new(youtube, address(first), renew), requests)
}

#[test]
fn carries_on_in_a_new_session() {
    let mut sessions = ["cut2", "good"].into_iter();
    let (mut r, requests) = reader("cut1", |_| Ok(sessions.next().map(address)));
    let mut out = Vec::new();
    r.open(0, None).unwrap();
    r.read_to_end(&mut out).unwrap();
    assert!(out == song());
    assert_eq!(*requests.borrow(), ["cut1:0", "cut1:1", "cut2:1", "good:1", "good:2", "good:3", "good:4", "good:4"]);
}

#[test]
fn jumps_ahead_in_a_cut_off_session() {
    let from = 3 * MEGABYTE + 5;
    let (mut r, _) = reader("cut", |_| Ok(Some(address("good"))));
    let mut out = Vec::new();
    r.open(from, None).unwrap();
    r.read_to_end(&mut out).unwrap();
    assert!(out == song()[from as usize..]);
}

#[test]
fn reads_only_the_part_asked_for() {
    let (mut r, requests) = reader("good", |_| Ok(None));
    let mut out = Vec::new();
    r.open(10, Some(MEGABYTE + 5)).unwrap();
    r.read_to_end(&mut out).unwrap();
    assert!(out == song()[10..MEGABYTE as usize + 15]);
    assert_eq!(requests.borrow().len(), 2);
}

#[test]
fn gives_up_when_every_session_is_cut_off() {
    let renewals = RefCell::new(0);
    let (mut r, _) = reader("cut", |_| {
        *renewals.borrow_mut() += 1;
        Ok(Some(address("cut")))
    });
    r.open(0, None).unwrap();
    assert!(r.read_to_end(&mut Vec::new()).is_err());
    assert_eq!(*renewals.borrow(), 8);
    // The player itself tries again a few times: that must not start another round.
    assert!(matches!(r.open(MEGABYTE, None), Err(OpenError::Status(403))));
    assert_eq!(*renewals.borrow(), 8);
}

#[test]
fn stops_when_the_song_is_now_another_file() {
    let (mut r, _) = reader("cut", |_| Ok(None));
    assert!(matches!(r.open(MEGABYTE, None), Err(OpenError::Status(403))));
    let url = |q: &str| Url::parse(&format!("https://x/?{q}")).unwrap();
    assert!(same_file(&url("itag=1&clen=2&rn=1"), &url("clen=2&itag=1")));
    assert!(!same_file(&url("itag=1&clen=2"), &url("itag=1")));
}

// ── equalizer ──

fn sine(hz: f64, amplitude: f64) -> Vec<i16> {
    (0..48000).flat_map(|i| {
        let x = (i as f64 / 48000.0 * hz * std::f64::consts::TAU).sin() * amplitude;
        [(x * 32767.0) as i16; 2]
    }).collect()
}

/// How much louder the second half got, in dB.
fn change(hz: f64, settings: Settings) -> f64 {
    let rms = |s: &[i16]| s[s.len() / 2..].iter().map(|&x| f64::from(x).powi(2)).sum::<f64>().sqrt();
    let before = sine(hz, 0.1);
    let mut after = before.clone();
    let mut eq = Equalizer::new(48000, 2);
    eq.set(settings);
    eq.process(&mut after);
    20.0 * (rms(&after) / rms(&before)).log10()
}

#[test]
fn boosts_only_the_chosen_band() {
    let mut s = Settings { enabled: true, ..Default::default() };
    s.gains[5] = 6.0;
    assert!((change(1000.0, s) - 6.0).abs() < 0.1);
    assert!(change(60.0, s).abs() < 0.2);
    s.preamp_db = -6.0;
    assert!(change(1000.0, s).abs() < 0.1);
}

#[test]
fn leaves_the_sound_alone_when_off() {
    let mut eq = Equalizer::new(48000, 2);
    eq.set(Settings { gains: [12.0; 10], ..Default::default() });
    let mut s = sine(1000.0, 0.5);
    eq.process(&mut s);
    assert_eq!(s, sine(1000.0, 0.5));
}

#[test]
fn never_wraps_around_when_too_loud() {
    let mut eq = Equalizer::new(48000, 2);
    eq.set(Settings { enabled: true, preamp_db: 12.0, ..Default::default() });
    let before = sine(100.0, 0.9);
    let mut after = before.clone();
    eq.process(&mut after);
    assert!(before.iter().zip(&after).all(|(&a, &b)| i32::from(a) * i32::from(b) >= 0));
}

/// Stereo has a way of its own through the equalizer: it has to sound like the other one.
#[test]
fn stereo_sounds_like_any_other() {
    let mut settings = Settings { enabled: true, preamp_db: 3.0, normalize: true, ..Default::default() };
    settings.gains = [6.0, 0.0, -4.0, 2.0, 0.0, 1.0, -1.0, 3.0, 0.0, 12.0];
    let left = sine(440.0, 0.8);
    let right = sine(97.0, 0.3);
    let (mut two, mut three) = (Equalizer::new(48000, 2), Equalizer::new(48000, 3));
    let mut stereo: Vec<i16> = left.chunks(2).zip(right.chunks(2)).flat_map(|(l, r)| [l[0], r[0]]).collect();
    let mut more: Vec<i16> = stereo.chunks(2).flat_map(|f| [f[0], f[1], 0]).collect();
    for (round, (a, b)) in stereo.chunks_mut(9600).zip(more.chunks_mut(14400)).enumerate() {
        settings.gains[4] = round as f32; // changed while playing
        two.set(settings);
        three.set(settings);
        two.process(a);
        three.process(b);
    }
    assert!(stereo.chunks(2).zip(more.chunks(3)).all(|(a, b)| a == &b[..2]));
}
