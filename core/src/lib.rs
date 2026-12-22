//! Sigil's logic without any Android in it. Networking goes through [`http::Http`], so the
//! platform decides how requests are made.

pub mod cloud;
pub mod equalizer;
pub mod http;
pub mod importer;
pub mod library;
pub mod lyrics;
pub mod models;
mod text;
pub mod translator;
pub mod wave;
pub mod youtube;

use std::fmt;

/// Something went wrong; the text is shown to the user as is.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Error(pub String);

impl Error {
    pub fn new(message: impl Into<String>) -> Self {
        Error(message.into())
    }
}

impl fmt::Display for Error {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(&self.0)
    }
}

impl std::error::Error for Error {}

pub type Result<T> = std::result::Result<T, Error>;
