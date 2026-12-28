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

#[test]
fn con_privilegios_usa_sh_directo_y_sin_ellos_rish() {
    use skipads_daemon::shell::shell_invocation;
    let (p, a) = shell_invocation(true, "input tap 1 2");
    assert_eq!(p, "sh");
    assert_eq!(a, vec!["-c".to_string(), "input tap 1 2".to_string()]);
    assert_eq!(shell_invocation(false, "x").0, "rish");
}
