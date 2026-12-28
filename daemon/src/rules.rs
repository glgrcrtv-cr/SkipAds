use regex::Regex;
use serde_json::Value;

pub const DEFAULT_KEYWORD: &str = "跳过";

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Action {
    Click,
    Back,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MatchField {
    Text,
    ContentDesc,
    ResourceId,
}

#[derive(Debug, Clone)]
pub struct CompiledRule {
    pub class: Option<String>,
    pub pattern: Regex,
    pub field: MatchField,
    pub action: Action,
}

#[derive(Debug, Clone)]
pub struct PackageRules {
    pub package: String,
    pub rules: Vec<CompiledRule>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RuleError {
    pub package: String,
    pub index: usize,
    pub reason: String,
}

fn default_rule() -> CompiledRule {
    CompiledRule {
        class: None,
        pattern: Regex::new(DEFAULT_KEYWORD).expect("default keyword is a valid regex"),
        field: MatchField::Text,
        action: Action::Click,
    }
}

fn parse_custom(package: &str, index: usize, item: &Value) -> Result<CompiledRule, RuleError> {
    let err = |reason: &str| RuleError {
        package: package.to_string(),
        index,
        reason: reason.to_string(),
    };
    let keyword = item.get("keyword").and_then(Value::as_str).unwrap_or(DEFAULT_KEYWORD);
    let pattern = Regex::new(keyword).map_err(|e| err(&format!("invalid regex: {e}")))?;
    let class = item
        .get("class")
        .and_then(Value::as_str)
        .filter(|s| !s.is_empty())
        .map(str::to_string);
    let field = match item.get("match").and_then(Value::as_str).unwrap_or("text") {
        "text" => MatchField::Text,
        "content-desc" => MatchField::ContentDesc,
        "resource-id" => MatchField::ResourceId,
        _ => return Err(err("unknown match field")),
    };
    let action = match item.get("action").and_then(Value::as_str).unwrap_or("click") {
        "click" => Action::Click,
        "back" => Action::Back,
        _ => return Err(err("unknown action")),
    };
    Ok(CompiledRule { class, pattern, field, action })
}

/// Parses the rules JSON. Invalid entries are reported in the error list and
/// skipped; loading never panics.
pub fn load_rules(json: &str) -> (Vec<PackageRules>, Vec<RuleError>) {
    let mut packages = Vec::new();
    let mut errors = Vec::new();

    let root: Value = match serde_json::from_str(json) {
        Ok(v) => v,
        Err(e) => {
            errors.push(RuleError {
                package: String::new(),
                index: 0,
                reason: format!("invalid json: {e}"),
            });
            return (packages, errors);
        }
    };
    let Some(entries) = root.as_array() else {
        errors.push(RuleError {
            package: String::new(),
            index: 0,
            reason: "root must be an array".to_string(),
        });
        return (packages, errors);
    };

    for entry in entries {
        let Some(package) = entry.get("package").and_then(Value::as_str) else {
            errors.push(RuleError {
                package: String::new(),
                index: 0,
                reason: "missing package".to_string(),
            });
            continue;
        };
        match entry.get("rule").and_then(Value::as_str).unwrap_or("") {
            "default" => packages.push(PackageRules {
                package: package.to_string(),
                rules: vec![default_rule()],
            }),
            "custom" => {
                let items = entry
                    .get("custom_rules")
                    .and_then(Value::as_array)
                    .cloned()
                    .unwrap_or_default();
                let mut rules = Vec::new();
                for (index, item) in items.iter().enumerate() {
                    match parse_custom(package, index, item) {
                        Ok(rule) => rules.push(rule),
                        Err(e) => errors.push(e),
                    }
                }
                packages.push(PackageRules { package: package.to_string(), rules });
            }
            _ => errors.push(RuleError {
                package: package.to_string(),
                index: 0,
                reason: "unknown rule type".to_string(),
            }),
        }
    }
    (packages, errors)
}
