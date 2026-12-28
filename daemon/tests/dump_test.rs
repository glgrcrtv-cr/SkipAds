use skipads_daemon::dump::{parse_dump, Rect};

const XML: &str = r#"<?xml version='1.0'?><hierarchy>
<node text="Omitir" content-desc="" resource-id="com.a:id/skip" class="android.widget.Button"
      clickable="true" bounds="[100,200][300,400]"/>
<node text="" content-desc="Patrocinado" resource-id="" class="android.view.View"
      clickable="false" bounds="[0,0][0,0]"/>
</hierarchy>"#;

#[test]
fn parsea_nodos_con_atributos() {
    let nodes = parse_dump(XML);
    assert_eq!(nodes.len(), 2);
    assert_eq!(nodes[0].text, "Omitir");
    assert_eq!(nodes[0].resource_id, "com.a:id/skip");
    assert!(nodes[0].clickable);
    assert_eq!(nodes[0].bounds.unwrap().center(), (200, 300));
}

#[test]
fn bounds_degenerado_no_es_valido() {
    let nodes = parse_dump(XML);
    assert!(!nodes[1].bounds.unwrap().is_valid());
}

#[test]
fn rect_valido_con_area() {
    let r = Rect { left: 100, top: 200, right: 300, bottom: 400 };
    assert!(r.is_valid());
}

#[test]
fn xml_vacio_o_roto_devuelve_vacio() {
    assert!(parse_dump("").is_empty());
    assert!(parse_dump("<hierarchy><node text=\"x\"").is_empty());
}
