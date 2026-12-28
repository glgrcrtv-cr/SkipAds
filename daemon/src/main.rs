use std::fs::{self, OpenOptions};
use std::io::Write;
use std::path::Path;
use std::time::{Duration, Instant};
use std::{env, thread};

use skipads_daemon::daemon::{append_log, step, Backoff};
use skipads_daemon::rules::{load_rules, PackageRules};
use skipads_daemon::scan::{broad_pattern, scan_once, Tracker};
use skipads_daemon::shell::RishShell;

const LOG_PATH: &str = "/data/local/tmp/skipads.log";
const LOG_MAX_BYTES: u64 = 512 * 1024;
const SCAN_PATH: &str = "/data/local/tmp/skipads_scan.jsonl";
const SCAN_COPY: &str = "/sdcard/Download/skipads_scan.jsonl";
const SCAN_INTERVAL: Duration = Duration::from_millis(700);

fn log(msg: &str) {
    let _ = append_log(Path::new(LOG_PATH), &format!("{msg}\n"), LOG_MAX_BYTES);
}

fn load(rules_path: &str) -> Vec<PackageRules> {
    let json = match fs::read_to_string(rules_path) {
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
    rules
}

/// Observation only: samples the UI for `secs` seconds and writes ad-related
/// appear/disappear events as JSON lines. It never taps.
fn scan(secs: u64, rules_path: &str) {
    let rules = load(rules_path);
    let pkgs: Vec<String> = rules.iter().map(|r| r.package.clone()).collect();
    log(&format!("scan started, {secs}s, {} packages", pkgs.len()));
    let mut file = match OpenOptions::new().create(true).write(true).truncate(true).open(SCAN_PATH) {
        Ok(f) => f,
        Err(e) => {
            log(&format!("cannot open {SCAN_PATH}: {e}"));
            std::process::exit(1);
        }
    };
    let shell = RishShell;
    let re = broad_pattern();
    let mut tracker = Tracker::new();
    let start = Instant::now();
    let mut last_copy = Instant::now();
    while start.elapsed() < Duration::from_secs(secs) {
        let t_ms = start.elapsed().as_millis() as u64;
        scan_once(&shell, &pkgs, &mut tracker, t_ms, &re, &mut |line| {
            let _ = writeln!(file, "{line}");
        });
        let _ = file.flush();
        if last_copy.elapsed() > Duration::from_secs(30) {
            let _ = fs::copy(SCAN_PATH, SCAN_COPY);
            last_copy = Instant::now();
        }
        thread::sleep(SCAN_INTERVAL);
    }
    let copied = fs::copy(SCAN_PATH, SCAN_COPY).is_ok();
    log(&format!("scan finished, copied to {SCAN_COPY}: {copied}"));
}

fn main() {
    let args: Vec<String> = env::args().collect();
    if args.get(1).map(String::as_str) == Some("--scan") {
        let secs = args.get(2).and_then(|s| s.parse().ok()).unwrap_or(300);
        let rules_path = args.get(3).cloned().unwrap_or_else(|| "/sdcard/app_rules.json".to_string());
        scan(secs, &rules_path);
        return;
    }

    let rules_path = args.get(1).cloned().unwrap_or_else(|| "/sdcard/app_rules.json".to_string());
    let rules = load(&rules_path);
    log(&format!("started, {} packages", rules.len()));

    let shell = RishShell;
    let mut backoff = Backoff::new();
    loop {
        let sleep_for = step(&shell, &rules, &mut backoff);
        thread::sleep(sleep_for);
    }
}
