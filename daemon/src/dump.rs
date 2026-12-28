use quick_xml::events::{BytesStart, Event};
use quick_xml::Reader;
use regex::Regex;
use std::sync::OnceLock;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Rect {
    pub left: i32,
    pub top: i32,
    pub right: i32,
    pub bottom: i32,
}

impl Rect {
    pub fn center(&self) -> (i32, i32) {
        ((self.left + self.right) / 2, (self.top + self.bottom) / 2)
    }

    pub fn is_valid(&self) -> bool {
        self.right > self.left && self.bottom > self.top
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Node {
    pub text: String,
    pub content_desc: String,
    pub resource_id: String,
    pub class: String,
    pub clickable: bool,
    pub bounds: Option<Rect>,
}

fn bounds_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]").expect("static regex"))
}

fn parse_bounds(s: &str) -> Option<Rect> {
    let caps = bounds_re().captures(s)?;
    let n = |i: usize| caps.get(i)?.as_str().parse::<i32>().ok();
    Some(Rect { left: n(1)?, top: n(2)?, right: n(3)?, bottom: n(4)? })
}

fn node_from(e: &BytesStart) -> Node {
    let mut node = Node {
        text: String::new(),
        content_desc: String::new(),
        resource_id: String::new(),
        class: String::new(),
        clickable: false,
        bounds: None,
    };
    for attr in e.attributes().flatten() {
        let value = match attr.unescape_value() {
            Ok(v) => v.into_owned(),
            Err(_) => continue,
        };
        match attr.key.as_ref() {
            b"text" => node.text = value,
            b"content-desc" => node.content_desc = value,
            b"resource-id" => node.resource_id = value,
            b"class" => node.class = value,
            b"clickable" => node.clickable = value == "true",
            b"bounds" => node.bounds = parse_bounds(&value),
            _ => {}
        }
    }
    node
}

/// Parses a uiautomator dump. Empty or malformed input yields the nodes read
/// before the error (possibly none); it never panics.
pub fn parse_dump(xml: &str) -> Vec<Node> {
    let mut reader = Reader::from_str(xml);
    let mut nodes = Vec::new();
    loop {
        match reader.read_event() {
            Ok(Event::Start(e)) | Ok(Event::Empty(e)) if e.name().as_ref() == b"node" => {
                nodes.push(node_from(&e));
            }
            Ok(Event::Eof) => break,
            Ok(_) => {}
            Err(_) => break,
        }
    }
    nodes
}
