use std::path::Path;
use std::{env, fs, thread};

use skipads_daemon::daemon::{append_log, step, Backoff};
use skipads_daemon::rules::load_rules;
use skipads_daemon::shell::RishShell;

const LOG_PATH: &str = "/data/local/tmp/skipads.log";
const LOG_MAX_BYTES: u64 = 512 * 1024;

fn log(msg: &str) {
    let _ = append_log(Path::new(LOG_PATH), &format!("{msg}\n"), LOG_MAX_BYTES);
}

fn main() {
    let rules_path = env::args().nth(1).unwrap_or_else(|| "/sdcard/app_rules.json".to_string());
    let json = match fs::read_to_string(&rules_path) {
        Ok(j) => j,
        Err(e) => {
            log(&format!("cannot read rules {rules_path}: {e}"));
            std::process::exit(1);
        }
    };
    let (rules, errors) = load_rules(&json);
    for e in &errors {
        log(&format!("rule error pkg={} index={}: {}", e.package, e.index, e.reason));
    }
    log(&format!("started, {} packages", rules.len()));

    let shell = RishShell;
    let mut backoff = Backoff::new();
    loop {
        let sleep_for = step(&shell, &rules, &mut backoff);
        thread::sleep(sleep_for);
    }
}
