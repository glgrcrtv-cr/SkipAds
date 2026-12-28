use skipads_daemon::rules::{load_rules, Action, MatchField};

#[test]
fn carga_regla_default_con_clave_por_defecto() {
    let (pkgs, errs) = load_rules(r#"[{"package":"com.a","rule":"default"}]"#);
    assert!(errs.is_empty());
    assert_eq!(pkgs[0].package, "com.a");
    assert_eq!(pkgs[0].rules[0].pattern.as_str(), "跳过");
    assert_eq!(pkgs[0].rules[0].action, Action::Click);
    assert_eq!(pkgs[0].rules[0].field, MatchField::Text);
}

#[test]
fn keyword_es_regex_y_match_default_text() {
    let json = r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"^Omitir$","action":"click"}]}]"#;
    let (pkgs, errs) = load_rules(json);
    assert!(errs.is_empty());
    assert!(pkgs[0].rules[0].pattern.is_match("Omitir"));
    assert!(!pkgs[0].rules[0].pattern.is_match("Omitir ahora"));
}

#[test]
fn regex_invalida_se_reporta_y_no_tumba_la_carga() {
    let json = r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"(abierto"},
        {"keyword":"ok"}]}]"#;
    let (pkgs, errs) = load_rules(json);
    assert_eq!(errs.len(), 1);
    assert_eq!(errs[0].package, "com.a");
    assert_eq!(errs[0].index, 0);
    assert_eq!(pkgs[0].rules.len(), 1);
}

#[test]
fn match_content_desc_y_resource_id() {
    let json = r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"Patrocinado","match":"content-desc"},
        {"keyword":"ad_.*","match":"resource-id","action":"back"}]}]"#;
    let (pkgs, _) = load_rules(json);
    assert_eq!(pkgs[0].rules[0].field, MatchField::ContentDesc);
    assert_eq!(pkgs[0].rules[1].field, MatchField::ResourceId);
    assert_eq!(pkgs[0].rules[1].action, Action::Back);
}

#[test]
fn class_opcional_se_conserva() {
    let json = r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"x","class":"com.a.MainActivity"}]}]"#;
    let (pkgs, _) = load_rules(json);
    assert_eq!(pkgs[0].rules[0].class.as_deref(), Some("com.a.MainActivity"));
}
