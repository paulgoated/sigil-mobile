//! The optional cloud server.

use crate::http::{Http, Request};
use crate::models::{Source, Track};
use crate::{Error, Result};
use serde::de::DeserializeOwned;
use serde_json::Value;
use url::Url;

pub struct Cloud {
    base: Url,
    token: String,
}

/// Accepts "1.2.3.4:8787", "http://…" or "https://…".
pub fn base_url(address: &str) -> Option<Url> {
    let s = address.trim().trim_end_matches('/');
    if s.is_empty() {
        return None;
    }
    let url = if s.contains("://") { Url::parse(s) } else { Url::parse(&format!("http://{s}")) };
    url.ok().filter(|u| matches!(u.scheme(), "http" | "https"))
}

impl Cloud {
    /// None until both the address and the token are filled in.
    pub fn new(address: &str, token: &str) -> Option<Self> {
        let token = token.trim();
        (!token.is_empty()).then_some(())?;
        Some(Cloud { base: base_url(address)?, token: token.into() })
    }

    fn url(&self, path: &[&str], query: &[(&str, &str)]) -> String {
        let mut url = self.base.clone();
        url.path_segments_mut().expect("http addresses have a path").pop_if_empty().extend(path);
        url.query_pairs_mut().extend_pairs(query).append_pair("token", &self.token);
        url.into()
    }

    fn get<T: DeserializeOwned>(&self, http: &dyn Http, url: String) -> Result<T> {
        let r = http.send(&Request::get(url)).map_err(|_| {
            Error::new("Can't reach the server. Check the address and that the VPS is up.")
        })?;
        if !r.ok() {
            return Err(error_message(r.code, &r.body));
        }
        serde_json::from_str(&r.body).map_err(|_| Error::new("The server's answer couldn't be read."))
    }

    /// What the server says about itself. Doesn't check the token.
    pub fn health(&self, http: &dyn Http) -> Result<Value> {
        self.get(http, self.url(&["api", "health"], &[]))
    }

    pub fn search(&self, http: &dyn Http, query: &str, source: Source) -> Result<Vec<Track>> {
        self.get(http, self.url(&["api", "search"], &[("q", query), ("source", source.wire()), ("limit", "25")]))
    }

    pub fn related(&self, http: &dyn Http, track: &Track) -> Result<Vec<Track>> {
        self.get(http, self.url(&["api", "related", &track.id], &[]))
    }

    pub fn audio_url(&self, track: &Track) -> String {
        self.url(&["api", "audio", track.source.wire(), &format!("{}.m4a", track.id)], &[])
    }

    /// Asks the server to start caching a track so it starts instantly later.
    pub fn prefetch(&self, http: &dyn Http, track: &Track) {
        let mut request = Request::get(self.url(&["api", "prefetch", track.source.wire(), &track.id], &[]));
        request.body = Some(String::new());
        let _ = http.send(&request);
    }

    /// Players only report "source error"; this asks the server for its real reason.
    pub fn diagnose(&self, http: &dyn Http, track: &Track) -> String {
        match http.send(&Request::get(self.audio_url(track)).header("Range", "bytes=0-1")) {
            Err(_) => "Can't reach the server.".into(),
            Ok(r) if r.ok() => "The track loaded on the server but couldn't be played.".into(),
            Ok(r) => error_message(r.code, &r.body).0,
        }
    }
}

fn error_message(code: u16, body: &str) -> Error {
    if code == 401 {
        return Error::new("The token was rejected. Check it in Settings.");
    }
    let parsed: Value = serde_json::from_str(body).unwrap_or_default();
    Error(parsed["detail"].as_str().or(parsed["error"].as_str())
        .map_or_else(|| format!("Server error {code}."), Into::into))
}
