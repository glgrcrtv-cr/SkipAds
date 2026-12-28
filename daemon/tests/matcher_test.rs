use skipads_daemon::dump::{Node, Rect};
use skipads_daemon::matcher::{decide, Decision};
use skipads_daemon::rules::{load_rules, PackageRules};

fn pkg(json: &str) -> PackageRules {
    load_rules(json).0.remove(0)
}

fn node(text: &str, desc: &str, rid: &str, clickable: bool, bounds: Option<Rect>) -> Node {
    Node {
        text: text.to_string(),
        content_desc: desc.to_string(),
        resource_id: rid.to_string(),
        class: "android.widget.Button".to_string(),
        clickable,
        bounds,
    }
}

const OK_BOUNDS: Option<Rect> = Some(Rect { left: 100, top: 200, right: 300, bottom: 400 });
const BAD_BOUNDS: Option<Rect> = Some(Rect { left: 0, top: 0, right: 0, bottom: 0 });

fn omitir_rules() -> PackageRules {
    pkg(r#"[{"package":"com.a","rule":"custom","custom_rules":[{"keyword":"Omitir"}]}]"#)
}

#[test]
fn tap_en_centro_del_nodo_clicable_que_coincide() {
    let nodes = vec![node("Omitir", "", "", true, OK_BOUNDS)];
    assert_eq!(decide(&omitir_rules(), "", &nodes), Decision::Tap { x: 200, y: 300 });
}

#[test]
fn nodo_no_clicable_no_genera_tap() {
    let nodes = vec![node("Omitir", "", "", false, OK_BOUNDS)];
    assert_eq!(decide(&omitir_rules(), "", &nodes), Decision::None);
}

#[test]
fn bounds_invalidos_no_generan_tap() {
    let nodes = vec![node("Omitir", "", "", true, BAD_BOUNDS)];
    assert_eq!(decide(&omitir_rules(), "", &nodes), Decision::None);
}

#[test]
fn nodo_sin_bounds_no_genera_tap() {
    let nodes = vec![node("Omitir", "", "", true, None)];
    assert_eq!(decide(&omitir_rules(), "", &nodes), Decision::None);
}

#[test]
fn clase_distinta_no_coincide() {
    let rules = pkg(r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"Omitir","class":"com.a.Main"}]}]"#);
    let nodes = vec![node("Omitir", "", "", true, OK_BOUNDS)];
    assert_eq!(decide(&rules, "com.a.Other", &nodes), Decision::None);
    assert_eq!(decide(&rules, "com.a.Main", &nodes), Decision::Tap { x: 200, y: 300 });
}

#[test]
fn back_no_requiere_bounds() {
    let rules = pkg(r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"actualizar","action":"back"}]}]"#);
    let nodes = vec![node("actualizar ahora", "", "", false, None)];
    assert_eq!(decide(&rules, "", &nodes), Decision::Back);
}

#[test]
fn content_desc_es_el_campo_comparado() {
    let rules = pkg(r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"Patrocinado","match":"content-desc"}]}]"#);
    let nodes = vec![node("", "Patrocinado", "", true, OK_BOUNDS)];
    assert_eq!(decide(&rules, "", &nodes), Decision::Tap { x: 200, y: 300 });
    let text_only = vec![node("Patrocinado", "", "", true, OK_BOUNDS)];
    assert_eq!(decide(&rules, "", &text_only), Decision::None);
}

#[test]
fn resource_id_con_regex() {
    let rules = pkg(r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"ad_.*","match":"resource-id"}]}]"#);
    let nodes = vec![node("", "", "com.a:id/ad_skip", true, OK_BOUNDS)];
    assert_eq!(decide(&rules, "", &nodes), Decision::Tap { x: 200, y: 300 });
}

#[test]
fn sin_coincidencias_devuelve_none() {
    let nodes = vec![node("Inicio", "", "", true, OK_BOUNDS)];
    assert_eq!(decide(&omitir_rules(), "", &nodes), Decision::None);
}

#[test]
fn regla_default_coincide_con_跳过() {
    let rules = pkg(r#"[{"package":"com.a","rule":"default"}]"#);
    let nodes = vec![node("跳过", "", "", true, OK_BOUNDS)];
    assert_eq!(decide(&rules, "", &nodes), Decision::Tap { x: 200, y: 300 });
}

#[test]
fn texto_hijo_no_clicable_dentro_de_boton_clicable_genera_tap_en_el_hijo() {
    let parent = node("", "", "", true, Some(Rect { left: 0, top: 100, right: 400, bottom: 300 }));
    let child = node("Omitir", "", "", false, Some(Rect { left: 100, top: 150, right: 200, bottom: 250 }));
    assert_eq!(decide(&omitir_rules(), "", &[parent, child]), Decision::Tap { x: 150, y: 200 });
}

#[test]
fn texto_no_clicable_fuera_de_todo_clicable_no_genera_tap() {
    let other = node("", "", "", true, Some(Rect { left: 500, top: 500, right: 600, bottom: 600 }));
    let child = node("Omitir", "", "", false, OK_BOUNDS);
    assert_eq!(decide(&omitir_rules(), "", &[other, child]), Decision::None);
}
