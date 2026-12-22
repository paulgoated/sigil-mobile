use crate::http::{Http, Request};
use serde_json::Value;

const USER_AGENT: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0";

pub const LANGUAGES: [(&str, &str); 12] = [
    ("id", "Indonesian"), ("en", "English"), ("ja", "Japanese"), ("ko", "Korean"),
    ("zh-CN", "Chinese"), ("es", "Spanish"), ("fr", "French"), ("de", "German"),
    ("ms", "Malay"), ("th", "Thai"), ("vi", "Vietnamese"), ("tl", "Filipino"),
];

/// Line-by-line translation through Google Translate's public web endpoint.
/// Returns one translation per input line, or None if it couldn't be matched up.
pub fn translate(http: &dyn Http, lines: &[String], target: &str) -> Option<Vec<String>> {
    let mut out = Vec::with_capacity(lines.len());
    // keep each request well under the endpoint's size limit
    for chunk in chunk_lines(lines, 3500) {
        let form = url::form_urlencoded::Serializer::new(String::new())
            .append_pair("q", &chunk.join("\n"))
            .finish();
        let mut request = Request::get(format!(
            "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl={target}&dt=t"
        ))
        .header("User-Agent", USER_AGENT)
        .header("Content-Type", "application/x-www-form-urlencoded");
        request.body = Some(form.into_bytes());
        let answer: Value = serde_json::from_str(&http.send(&request).ok()?.body).ok()?;
        let text = answer.get(0)?.as_array()?.iter()
            .map(|part| part.get(0)?.as_str())
            .collect::<Option<String>>()?;
        let got: Vec<&str> = text.split('\n').collect();
        if got.len() != chunk.len() {
            return None;
        }
        out.extend(got.into_iter().map(|s| s.trim().to_string()));
    }
    Some(out)
}

fn chunk_lines(lines: &[String], max_chars: usize) -> Vec<&[String]> {
    let mut chunks = Vec::new();
    let (mut start, mut size) = (0, 0);
    for (i, line) in lines.iter().enumerate() {
        let len = line.chars().count();
        if size + len > max_chars && i > start {
            chunks.push(&lines[start..i]);
            (start, size) = (i, 0);
        }
        size += len + 1;
    }
    if start < lines.len() {
        chunks.push(&lines[start..]);
    }
    chunks
}
