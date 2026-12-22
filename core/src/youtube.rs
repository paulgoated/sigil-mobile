//! Reads googlevideo streams in 1 MB range requests, each tagged with an increasing `rn`
//! number like YouTube's own players. Big single requests get throttled or cut off.
//!
//! About one YouTube session in five serves only the first megabyte and answers 403 to the rest.
//! An address that expired, or was made on another network, is refused the same way. A renewed
//! address then gives the same file from a new session, and reading goes on where it stopped.

use std::io::{self, Read};
use url::Url;

const CHUNK: u64 = 1 << 20;
/// New sessions tried in a row before giving up.
const MAX_RENEWALS: u32 = 8;

#[derive(Debug)]
pub enum OpenError {
    /// The server answered with this HTTP status.
    Status(u16),
    Io(io::Error),
}

impl From<OpenError> for io::Error {
    fn from(e: OpenError) -> Self {
        match e {
            OpenError::Status(code) => io::Error::other(format!("YouTube answered {code}")),
            OpenError::Io(e) => e,
        }
    }
}

/// Makes the actual requests, with the headers the address needs.
pub trait Upstream {
    type Body: Read;
    /// Requests `length` bytes from `position`. Also returns how many are coming, when the server says.
    fn open(&mut self, url: &Url, position: u64, length: u64) -> Result<(Self::Body, Option<u64>), OpenError>;
}

pub fn is_youtube_stream(url: &Url) -> bool {
    url.host_str().is_some_and(|h| h.ends_with("googlevideo.com")) && url.path().starts_with("/videoplayback")
}

/// Whether two addresses give the same file. Another file can't be continued from the middle.
pub fn same_file(a: &Url, b: &Url) -> bool {
    let value = |u: &Url, name: &str| u.query_pairs().find(|(k, _)| k == name).map(|(_, v)| v.into_owned());
    ["itag", "clen", "lmt"].iter().all(|k| value(a, k) == value(b, k))
}

pub struct ChunkedReader<U: Upstream, R> {
    upstream: U,
    renew: R,
    url: Url,
    position: u64,
    end: Option<u64>,
    body: Option<U::Body>,
    left: u64,
    read_this_chunk: u64,
    last_chunk: bool,
    request_number: u64,
    renewals: u32,
}

/// `renew` gets the refused address and returns a new one for the same file, or None if there
/// isn't one (see [`same_file`]).
impl<U: Upstream, R: FnMut(&Url) -> io::Result<Option<Url>>> ChunkedReader<U, R> {
    pub fn new(upstream: U, url: Url, renew: R) -> Self {
        ChunkedReader {
            upstream, renew, url,
            position: 0, end: None, body: None, left: 0, read_this_chunk: 0,
            last_chunk: false, request_number: 0, renewals: 0,
        }
    }

    /// Starts reading at `position`, up to `length` bytes. Call this before reading, and to seek.
    /// The count of failed sessions carries over, so a player that retries doesn't start another round.
    pub fn open(&mut self, position: u64, length: Option<u64>) -> Result<(), OpenError> {
        self.position = position;
        self.end = length.map(|n| position + n);
        self.last_chunk = false;
        self.open_chunk()
    }

    fn open_chunk(&mut self) -> Result<(), OpenError> {
        self.body = None;
        self.left = 0;
        self.read_this_chunk = 0;
        let want = self.end.map_or(CHUNK, |end| CHUNK.min(end.saturating_sub(self.position)));
        if want == 0 {
            self.last_chunk = true;
            return Ok(());
        }
        let (body, coming) = loop {
            let mut url = self.url.clone();
            url.query_pairs_mut().append_pair("rn", &self.request_number.to_string());
            self.request_number += 1;
            match self.upstream.open(&url, self.position, want) {
                Ok(answer) => break answer,
                Err(OpenError::Status(416)) => {
                    self.last_chunk = true;
                    return Ok(());
                }
                Err(OpenError::Status(403)) if self.renewals < MAX_RENEWALS => {
                    self.renewals += 1;
                    match (self.renew)(&self.url).map_err(OpenError::Io)? {
                        Some(fresh) => self.url = fresh,
                        None => return Err(OpenError::Status(403)),
                    }
                }
                Err(e) => return Err(e),
            }
        };
        self.renewals = 0;
        self.body = Some(body);
        self.left = coming.unwrap_or(want);
        self.last_chunk = self.left < want || self.end.is_some_and(|end| self.position + self.left >= end);
        Ok(())
    }
}

impl<U: Upstream, R: FnMut(&Url) -> io::Result<Option<Url>>> Read for ChunkedReader<U, R> {
    fn read(&mut self, buffer: &mut [u8]) -> io::Result<usize> {
        if buffer.is_empty() {
            return Ok(0);
        }
        loop {
            if self.left == 0 {
                self.body = None;
                if self.last_chunk {
                    return Ok(0);
                }
                self.open_chunk()?;
                if self.left == 0 {
                    return Ok(0);
                }
            }
            let Some(body) = &mut self.body else { return Ok(0) };
            let most = (buffer.len() as u64).min(self.left) as usize;
            let n = body.read(&mut buffer[..most])? as u64;
            if n == 0 {
                // The server ended this chunk early: carry on from where it stopped,
                // unless it sent nothing at all, which means the stream is over.
                self.last_chunk |= self.read_this_chunk == 0;
                self.left = 0;
                continue;
            }
            self.position += n;
            self.read_this_chunk += n;
            self.left -= n;
            return Ok(n as usize);
        }
    }
}
