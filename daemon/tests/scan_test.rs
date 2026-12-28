use std::cell::RefCell;

use skipads_daemon::dump::parse_dump;
use skipads_daemon::scan::{broad_pattern, scan_once, Tracker};
use skipads_daemon::shell::{Shell, ShellError};

fn xml(desc: &str) -> String {
    format!(
        r#"<hierarchy><node text="" content-desc="{desc}" resource-id="" class="android.view.ViewGroup"
        clickable="true" bounds="[0,100][720,500]"/>
        <node text="Inicio" content-desc="" resource-id="" class="android.widget.TextView"
        clickable="false" bounds="[0,0][100,50]"/></hierarchy>"#
    )
}

#[test]
fn detecta_aparicion_y_desaparicion_con_duracion() {
    let re = broad_pattern();
    let mut tr = Tracker::new();
    let with_ad = parse_dump(&xml("Patrocinado - Una Navidad"));
    let without = parse_dump(&xml("Video normal"));

    let first = tr.observe(1000, "com.google.android.youtube", "Main", &with_ad, &re);
    assert!(first.iter().any(|l| l.contains("\"ev\":\"app\"")));
    assert!(first.iter().any(|l| l.contains("\"ev\":\"appear\"") && l.contains("Patrocinado")));

    assert!(tr.observe(2000, "com.google.android.youtube", "Main", &with_ad, &re).is_empty());

    let last = tr.observe(8000, "com.google.android.youtube", "Main", &without, &re);
    assert_eq!(last.len(), 1);
    assert!(last[0].contains("\"ev\":\"disappear\"") && last[0].contains("\"dur_ms\":7000"));
}

#[test]
fn texto_sin_relacion_con_anuncios_no_se_registra() {
    let re = broad_pattern();
    let mut tr = Tracker::new();
    let nodes = parse_dump(&xml("Video normal"));
    let ev = tr.observe(0, "com.a", "", &nodes, &re);
    assert!(ev.iter().all(|l| !l.contains("appear")));
}

struct Scripted {
    pkg: String,
    dumps: RefCell<Vec<String>>,
}

impl Shell for Scripted {
    fn foreground_package(&self) -> Result<String, ShellError> {
        Ok(self.pkg.clone())
    }
    fn foreground_class(&self) -> Result<String, ShellError> {
        Ok("Main".into())
    }
    fn dump_ui(&self) -> Result<String, ShellError> {
        Ok(self.dumps.borrow_mut().remove(0))
    }
    fn tap(&self, _: i32, _: i32) -> Result<(), ShellError> {
        panic!("scan must never tap");
    }
    fn back(&self) -> Result<(), ShellError> {
        panic!("scan must never press back");
    }
}

#[test]
fn scan_once_solo_vuelca_paquetes_vigilados_y_nunca_toca() {
    let re = broad_pattern();
    let mut tr = Tracker::new();
    let mut lines = Vec::new();
    let watched = Scripted { pkg: "com.a".into(), dumps: RefCell::new(vec![xml("Sponsored")]) };
    assert!(scan_once(&watched, &["com.a".to_string()], &mut tr, 0, &re, &mut |l| lines.push(l)));
    assert!(lines.iter().any(|l| l.contains("Sponsored")));

    let other = Scripted { pkg: "com.b".into(), dumps: RefCell::new(vec![]) };
    assert!(scan_once(&other, &["com.a".to_string()], &mut tr, 1, &re, &mut |l| lines.push(l)));
}
