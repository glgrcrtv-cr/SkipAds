use skipads_daemon::rules::load_rules;

#[test]
fn preset_carga_sin_errores_e_incluye_las_cuatro_apps() {
    let json = std::fs::read_to_string("../app/src/main/assets/app_rules.json").unwrap();
    let (pkgs, errs) = load_rules(&json);
    assert!(errs.is_empty(), "{errs:?}");
    for p in [
        "com.facebook.katana",
        "com.instagram.android",
        "com.google.android.youtube",
        "com.google.android.googlequicksearchbox",
    ] {
        let rules = pkgs.iter().find(|r| r.package == p).expect(p);
        assert!(rules.rules.len() >= 3);
    }
}

#[test]
fn regex_omitir_acepta_variantes_y_rechaza_texto_largo() {
    let json = std::fs::read_to_string("../app/src/main/assets/app_rules.json").unwrap();
    let (pkgs, _) = load_rules(&json);
    let yt = pkgs.iter().find(|r| r.package == "com.google.android.youtube").unwrap();
    let re = &yt.rules[0].pattern;
    for ok in ["Omitir", "Skip Ads", "omitir anuncio", "SALTAR ANUNCIOS"] {
        assert!(re.is_match(ok), "{ok}");
    }
    assert!(!re.is_match("Omitir intro del video"));
}
