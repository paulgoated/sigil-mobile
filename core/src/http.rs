use crate::Result;
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct Request {
    pub url: String,
    pub headers: Vec<(String, String)>,
    /// A POST with this body; None is a GET.
    pub body: Option<String>,
}

impl Request {
    pub fn get(url: impl Into<String>) -> Self {
        Request { url: url.into(), headers: Vec::new(), body: None }
    }

    pub fn header(mut self, name: &str, value: &str) -> Self {
        self.headers.push((name.into(), value.into()));
        self
    }
}

#[derive(Debug, Clone, Deserialize)]
pub struct Response {
    pub code: u16,
    /// Where the request ended up after redirects.
    pub url: String,
    pub body: String,
}

impl Response {
    pub fn ok(&self) -> bool {
        (200..300).contains(&self.code)
    }
}

/// Follows redirects. An `Err` means no answer came back at all.
pub trait Http: Sync {
    fn send(&self, request: &Request) -> Result<Response>;
}
