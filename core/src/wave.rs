//! "My Wave": songs related to what you've been playing and liking, mixed together and without
//! the ones you played recently.

use crate::models::{distinct, Track};
use std::collections::HashSet;

/// The songs to look up related songs for. `liked` is the favorites in random order.
/// When this is empty, there's nothing to go on yet: use a search for "top hits".
pub fn seeds(history: &[Track], liked: &[Track]) -> Vec<Track> {
    let radio = |list: &[Track], n| -> Vec<Track> {
        list.iter().filter(|t| t.supports_radio()).take(n).cloned().collect()
    };
    let mut out = distinct(radio(history, 3).into_iter().chain(radio(liked, 2)));
    out.truncate(4);
    out
}

/// Mixes the related songs of each seed.
pub fn mix(lists: &[Vec<Track>], history: &[Track]) -> Vec<Track> {
    let recent: HashSet<String> =
        history.iter().filter(|t| t.supports_radio()).take(30).map(Track::key).collect();
    let longest = lists.iter().map(Vec::len).max().unwrap_or(0);
    let mixed = (0..longest).flat_map(|i| lists.iter().filter_map(move |l| l.get(i)));
    let mut out = distinct(mixed.filter(|t| !recent.contains(&t.key())).cloned());
    out.truncate(30);
    out
}
