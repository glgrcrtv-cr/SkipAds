use skipads_daemon::shell::parse_focus;

#[test]
fn parsea_paquete_y_clase_del_foco() {
    let line = "  mCurrentFocus=Window{1a2b u0 com.a/com.a.MainActivity}";
    assert_eq!(
        parse_focus(line),
        Some(("com.a".to_string(), "com.a.MainActivity".to_string()))
    );
}

#[test]
fn clase_relativa_se_resuelve_con_el_paquete() {
    let line = "mCurrentFocus=Window{1a2b u0 com.a/.Main}";
    assert_eq!(parse_focus(line), Some(("com.a".to_string(), "com.a.Main".to_string())));
}

#[test]
fn linea_sin_foco_devuelve_none() {
    assert_eq!(parse_focus("mCurrentFocus=null"), None);
}
