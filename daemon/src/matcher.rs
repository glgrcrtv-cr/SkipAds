use crate::dump::Node;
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
                    if !node.clickable {
                        continue;
                    }
                    let Some(bounds) = node.bounds else { continue };
                    if !bounds.is_valid() {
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
