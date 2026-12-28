use std::fs::{self, OpenOptions};
use std::io::{self, Write};
use std::path::Path;
use std::time::Duration;

use crate::dump::parse_dump;
use crate::matcher::{decide, Decision};
use crate::rules::PackageRules;
use crate::shell::Shell;

pub const ACTIVE_INTERVAL: Duration = Duration::from_millis(500);
pub const IDLE_INTERVAL: Duration = Duration::from_secs(2);
const BACKOFF_START: Duration = Duration::from_secs(1);
const BACKOFF_MAX: Duration = Duration::from_secs(30);

/// Doubles on each error up to 30 s; resets on success.
pub struct Backoff {
    current: Duration,
}

impl Backoff {
    pub fn new() -> Self {
        Backoff { current: BACKOFF_START }
    }

    pub fn on_error(&mut self) -> Duration {
        let wait = self.current;
        self.current = (self.current * 2).min(BACKOFF_MAX);
        wait
    }

    pub fn on_ok(&mut self) {
        self.current = BACKOFF_START;
    }
}

impl Default for Backoff {
    fn default() -> Self {
        Self::new()
    }
}

/// One polling cycle. Returns how long to sleep before the next cycle.
pub fn step(shell: &dyn Shell, rules: &[PackageRules], backoff: &mut Backoff) -> Duration {
    let Ok(pkg) = shell.foreground_package() else {
        return backoff.on_error();
    };
    let Some(pkg_rules) = rules.iter().find(|r| r.package == pkg) else {
        backoff.on_ok();
        return IDLE_INTERVAL;
    };
    let Ok(class) = shell.foreground_class() else {
        return backoff.on_error();
    };
    let Ok(xml) = shell.dump_ui() else {
        return backoff.on_error();
    };
    let nodes = parse_dump(&xml);
    let acted = match decide(pkg_rules, &class, &nodes) {
        Decision::Tap { x, y } => shell.tap(x, y),
        Decision::Back => shell.back(),
        Decision::None => Ok(()),
    };
    if acted.is_err() {
        return backoff.on_error();
    }
    backoff.on_ok();
    ACTIVE_INTERVAL
}

/// Appends a line; when the file would exceed `max_bytes`, it is moved to
/// `<name>.1` first, so the log never grows past one rotation.
pub fn append_log(path: &Path, msg: &str, max_bytes: u64) -> io::Result<()> {
    if let Ok(meta) = fs::metadata(path) {
        if meta.len() + msg.len() as u64 > max_bytes {
            let mut rotated = path.as_os_str().to_owned();
            rotated.push(".1");
            fs::rename(path, rotated)?;
        }
    }
    let mut file = OpenOptions::new().create(true).append(true).open(path)?;
    file.write_all(msg.as_bytes())
}
