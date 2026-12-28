use std::process::Command;

#[derive(Debug, thiserror::Error)]
pub enum ShellError {
    #[error("shell command failed: {0}")]
    Failed(String),
}

pub trait Shell {
    fn foreground_package(&self) -> Result<String, ShellError>;
    fn foreground_class(&self) -> Result<String, ShellError>;
    fn dump_ui(&self) -> Result<String, ShellError>;
    fn tap(&self, x: i32, y: i32) -> Result<(), ShellError>;
    fn back(&self) -> Result<(), ShellError>;
}

/// Parses a `mCurrentFocus=Window{... pkg/cls}` line into (package, class).
/// A relative class such as `.Main` is resolved against the package.
pub fn parse_focus(line: &str) -> Option<(String, String)> {
    if !line.contains("mCurrentFocus=Window") {
        return None;
    }
    let token = line
        .split_whitespace()
        .find(|t| t.contains('/'))?
        .trim_end_matches('}');
    let (pkg, cls) = token.split_once('/')?;
    let class = if let Some(rest) = cls.strip_prefix('.') {
        format!("{pkg}.{rest}")
    } else {
        cls.to_string()
    };
    Some((pkg.to_string(), class))
}

pub const DUMP_PATH: &str = "/data/local/tmp/skipads_dump.xml";

/// Picks the program and arguments for a shell command. Already running as
/// shell/root (started by Shizuku) means `sh -c`; otherwise go through `rish`.
pub fn shell_invocation(direct: bool, cmd: &str) -> (&'static str, Vec<String>) {
    let program = if direct { "sh" } else { "rish" };
    (program, vec!["-c".to_string(), cmd.to_string()])
}

/// True when this process already has shell (2000) or root (0) privileges.
fn running_privileged() -> bool {
    use std::os::unix::fs::MetadataExt;
    std::fs::metadata("/proc/self")
        .map(|m| m.uid() == 2000 || m.uid() == 0)
        .unwrap_or(false)
}

pub const LOG_PATH: &str = "/data/local/tmp/skipads.log";

fn log_error(msg: &str) {
    let _ = crate::daemon::append_log(
        std::path::Path::new(LOG_PATH),
        &format!("shell error: {}\n", msg.trim()),
        512 * 1024,
    );
}

/// Runs commands with shell privileges: directly when already uid 2000,
/// through `rish` (Shizuku) when started from Termux.
pub struct RishShell;

impl RishShell {
    fn run(&self, cmd: &str) -> Result<String, ShellError> {
        let (program, args) = shell_invocation(running_privileged(), cmd);
        let out = Command::new(program)
            .args(&args)
            .output()
            .map_err(|e| {
                let msg = format!("{program}: {e}");
                log_error(&msg);
                ShellError::Failed(msg)
            })?;
        if !out.status.success() {
            let msg = String::from_utf8_lossy(&out.stderr).into_owned();
            log_error(&format!("`{cmd}` -> {msg}"));
            return Err(ShellError::Failed(msg));
        }
        Ok(String::from_utf8_lossy(&out.stdout).into_owned())
    }

    fn focus(&self) -> Result<(String, String), ShellError> {
        let out = self.run("dumpsys window | grep mCurrentFocus")?;
        parse_focus(out.lines().next().unwrap_or(""))
            .ok_or_else(|| ShellError::Failed("no focus window".into()))
    }
}

impl Shell for RishShell {
    fn foreground_package(&self) -> Result<String, ShellError> {
        self.focus().map(|(p, _)| p)
    }

    fn foreground_class(&self) -> Result<String, ShellError> {
        self.focus().map(|(_, c)| c)
    }

    fn dump_ui(&self) -> Result<String, ShellError> {
        self.run(&format!("uiautomator dump {DUMP_PATH} >/dev/null && cat {DUMP_PATH}"))
    }

    fn tap(&self, x: i32, y: i32) -> Result<(), ShellError> {
        self.run(&format!("input tap {x} {y}")).map(|_| ())
    }

    fn back(&self) -> Result<(), ShellError> {
        self.run("input keyevent 4").map(|_| ())
    }
}
