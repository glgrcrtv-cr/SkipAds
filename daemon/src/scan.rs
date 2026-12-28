use std::collections::HashMap;

use regex::Regex;
use serde_json::json;

use crate::dump::{parse_dump, Node};
use crate::shell::Shell;

/// Broad pattern for the scan: anything that looks like an ad label or an
/// ad control, in Spanish or English.
pub fn broad_pattern() -> Regex {
    Regex::new(
        r"(?i)patrocinad|sponsor|anunci|promocionad|promoted|publicidad|omitir|saltar|\bskip|\bads?\b|ad_|_ad\b|_ads\b|adview",
    )
    .expect("static regex")
}

fn matches(node: &Node, re: &Regex) -> bool {
    re.is_match(&node.text) || re.is_match(&node.content_desc) || re.is_match(&node.resource_id)
}

fn cut(s: &str) -> String {
    s.chars().take(200).collect()
}

#[derive(Clone, PartialEq, Eq, Hash)]
struct Key {
    pkg: String,
    text: String,
    desc: String,
    rid: String,
    class: String,
}

/// Turns a stream of UI samples into appear/disappear events, one JSON line
/// each, so ad lifetimes and the controls around them can be read afterwards.
pub struct Tracker {
    seen: HashMap<Key, u64>,
    last_pkg: Option<String>,
}

impl Tracker {
    pub fn new() -> Self {
        Tracker { seen: HashMap::new(), last_pkg: None }
    }

    pub fn observe(
        &mut self,
        t_ms: u64,
        pkg: &str,
        activity: &str,
        nodes: &[Node],
        re: &Regex,
    ) -> Vec<String> {
        let mut out = Vec::new();
        if self.last_pkg.as_deref() != Some(pkg) {
            out.push(json!({"t": t_ms, "ev": "app", "pkg": pkg, "activity": activity}).to_string());
            self.last_pkg = Some(pkg.to_string());
        }
        let mut current: HashMap<Key, &Node> = HashMap::new();
        for n in nodes.iter().filter(|n| matches(n, re)) {
            let key = Key {
                pkg: pkg.to_string(),
                text: cut(&n.text),
                desc: cut(&n.content_desc),
                rid: n.resource_id.clone(),
                class: n.class.clone(),
            };
            current.entry(key).or_insert(n);
        }
        for (key, n) in &current {
            if !self.seen.contains_key(key) {
                self.seen.insert(key.clone(), t_ms);
                let b = n.bounds.map(|r| [r.left, r.top, r.right, r.bottom]);
                out.push(
                    json!({"t": t_ms, "ev": "appear", "pkg": pkg, "activity": activity,
                           "text": key.text, "desc": key.desc, "rid": key.rid,
                           "class": key.class, "clickable": n.clickable, "bounds": b})
                    .to_string(),
                );
            }
        }
        let gone: Vec<Key> = self.seen.keys().filter(|k| !current.contains_key(*k)).cloned().collect();
        for key in gone {
            let first = self.seen.remove(&key).unwrap_or(t_ms);
            out.push(
                json!({"t": t_ms, "ev": "disappear", "pkg": key.pkg, "text": key.text,
                       "desc": key.desc, "rid": key.rid, "dur_ms": t_ms.saturating_sub(first)})
                .to_string(),
            );
        }
        out
    }
}

impl Default for Tracker {
    fn default() -> Self {
        Self::new()
    }
}

/// One scan sample. Observation only: it never taps. Returns false when the
/// foreground app could not be read.
pub fn scan_once(
    shell: &dyn Shell,
    pkgs: &[String],
    tracker: &mut Tracker,
    t_ms: u64,
    re: &Regex,
    sink: &mut dyn FnMut(String),
) -> bool {
    let Ok(pkg) = shell.foreground_package() else {
        return false;
    };
    let activity = shell.foreground_class().unwrap_or_default();
    let nodes = if pkgs.contains(&pkg) {
        shell.dump_ui().map(|x| parse_dump(&x)).unwrap_or_default()
    } else {
        Vec::new()
    };
    for line in tracker.observe(t_ms, &pkg, &activity, &nodes, re) {
        sink(line);
    }
    true
}
