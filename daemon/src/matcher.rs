use crate::dump::{Node, Rect};
use crate::rules::{Action, MatchField, PackageRules};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Decision {
    Tap { x: i32, y: i32 },
    Back,
    None,
}

fn field_value<'a>(node: &'a Node, field: MatchField) -> &'a str {
    match field {
        MatchField::Text => &node.text,
        MatchField::ContentDesc => &node.content_desc,
        MatchField::ResourceId => &node.resource_id,
    }
}

fn contains(outer: Rect, inner: Rect) -> bool {
    outer.left <= inner.left
        && outer.top <= inner.top
        && outer.right >= inner.right
        && outer.bottom >= inner.bottom
}

/// A node is tappable when it is clickable itself or sits inside a clickable
/// node (uiautomator puts the label in a non-clickable child of the button).
fn tappable(node: &Node, bounds: Rect, nodes: &[Node]) -> bool {
    node.clickable
        || nodes.iter().any(|o| {
            o.clickable && o.bounds.is_some_and(|ob| ob.is_valid() && contains(ob, bounds))
        })
}

/// First matching rule wins, scanning rules in order and then nodes in order.
/// `Click` needs a clickable node with valid bounds; `Back` needs only a match.
pub fn decide(rules: &PackageRules, class: &str, nodes: &[Node]) -> Decision {
    for rule in &rules.rules {
        if let Some(wanted) = &rule.class {
            if wanted != class {
                continue;
            }
        }
        for node in nodes {
            if !rule.pattern.is_match(field_value(node, rule.field)) {
                continue;
            }
            match rule.action {
                Action::Back => return Decision::Back,
                Action::Click => {
                    let Some(bounds) = node.bounds else { continue };
                    if !bounds.is_valid() || !tappable(node, bounds, nodes) {
                        continue;
                    }
                    let (x, y) = bounds.center();
                    return Decision::Tap { x, y };
                }
            }
        }
    }
    Decision::None
}
