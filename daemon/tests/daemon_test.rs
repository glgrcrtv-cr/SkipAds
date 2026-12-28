use std::cell::{Cell, RefCell};
use std::path::PathBuf;
use std::time::Duration;

use skipads_daemon::daemon::{append_log, step, Backoff, ACTIVE_INTERVAL, IDLE_INTERVAL};
use skipads_daemon::rules::{load_rules, PackageRules};
use skipads_daemon::shell::{Shell, ShellError};

struct FakeShell {
    pkg: String,
    class: String,
    dump: Option<String>,
    taps: RefCell<Vec<(i32, i32)>>,
    backs: Cell<u32>,
    dumps: Cell<u32>,
}

impl FakeShell {
    fn new(pkg: &str, dump: Option<&str>) -> Self {
        FakeShell {
            pkg: pkg.to_string(),
            class: "com.a.Main".to_string(),
            dump: dump.map(str::to_string),
            taps: RefCell::new(Vec::new()),
            backs: Cell::new(0),
            dumps: Cell::new(0),
        }
    }
}

impl Shell for FakeShell {
    fn foreground_package(&self) -> Result<String, ShellError> {
        Ok(self.pkg.clone())
    }
    fn foreground_class(&self) -> Result<String, ShellError> {
        Ok(self.class.clone())
    }
    fn dump_ui(&self) -> Result<String, ShellError> {
        self.dumps.set(self.dumps.get() + 1);
        self.dump.clone().ok_or_else(|| ShellError::Failed("boom".into()))
    }
    fn tap(&self, x: i32, y: i32) -> Result<(), ShellError> {
        self.taps.borrow_mut().push((x, y));
        Ok(())
    }
    fn back(&self) -> Result<(), ShellError> {
        self.backs.set(self.backs.get() + 1);
        Ok(())
    }
}

fn rules() -> Vec<PackageRules> {
    load_rules(
        r#"[{"package":"com.a","rule":"custom","custom_rules":[{"keyword":"Omitir"}]}]"#,
    )
    .0
}

const DUMP_WITH_SKIP: &str = r#"<hierarchy>
<node text="Omitir" content-desc="" resource-id="" class="android.widget.Button"
      clickable="true" bounds="[100,200][300,400]"/>
</hierarchy>"#;

#[test]
fn paquete_gestionado_con_boton_hace_tap_en_el_centro() {
    let shell = FakeShell::new("com.a", Some(DUMP_WITH_SKIP));
    let mut backoff = Backoff::new();
    let next = step(&shell, &rules(), &mut backoff);
    assert_eq!(*shell.taps.borrow(), vec![(200, 300)]);
    assert_eq!(next, ACTIVE_INTERVAL);
}

#[test]
fn paquete_no_gestionado_no_vuelca_la_ui() {
    let shell = FakeShell::new("com.otra", Some(DUMP_WITH_SKIP));
    let mut backoff = Backoff::new();
    let next = step(&shell, &rules(), &mut backoff);
    assert_eq!(shell.dumps.get(), 0);
    assert!(shell.taps.borrow().is_empty());
    assert_eq!(next, IDLE_INTERVAL);
}

#[test]
fn dump_fallido_no_toca_y_aplica_backoff() {
    let shell = FakeShell::new("com.a", None);
    let mut backoff = Backoff::new();
    assert_eq!(step(&shell, &rules(), &mut backoff), Duration::from_secs(1));
    assert_eq!(step(&shell, &rules(), &mut backoff), Duration::from_secs(2));
    assert!(shell.taps.borrow().is_empty());
}

#[test]
fn dump_vacio_no_toca() {
    let shell = FakeShell::new("com.a", Some(""));
    let mut backoff = Backoff::new();
    let next = step(&shell, &rules(), &mut backoff);
    assert!(shell.taps.borrow().is_empty());
    assert_eq!(next, ACTIVE_INTERVAL);
}

#[test]
fn backoff_se_reinicia_tras_exito() {
    let mut backoff = Backoff::new();
    backoff.on_error();
    backoff.on_error();
    backoff.on_ok();
    assert_eq!(backoff.on_error(), Duration::from_secs(1));
}

#[test]
fn log_rota_al_superar_el_limite() {
    let dir: PathBuf = std::env::temp_dir().join(format!("skipads-log-{}", std::process::id()));
    std::fs::create_dir_all(&dir).unwrap();
    let path = dir.join("skipads.log");
    std::fs::write(&path, vec![b'x'; 100]).unwrap();
    append_log(&path, "nuevo\n", 50).unwrap();
    assert_eq!(std::fs::read_to_string(&path).unwrap(), "nuevo\n");
    assert!(dir.join("skipads.log.1").exists());
    std::fs::remove_dir_all(&dir).unwrap();
}
