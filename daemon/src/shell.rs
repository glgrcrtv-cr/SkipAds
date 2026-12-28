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

/// Runs commands through `rish` (Shizuku shell, uid 2000).
pub struct RishShell;

impl RishShell {
    fn run(&self, cmd: &str) -> Result<String, ShellError> {
        let out = Command::new("rish")
            .arg("-c")
            .arg(cmd)
            .output()
            .map_err(|e| ShellError::Failed(e.to_string()))?;
        if !out.status.success() {
            return Err(ShellError::Failed(String::from_utf8_lossy(&out.stderr).into_owned()));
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
