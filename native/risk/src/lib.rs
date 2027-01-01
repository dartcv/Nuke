//! Looks at this device and at this process for what a careful user wants to know: a debugger, an injected library, changed
//! code, root, an open bootloader (docs/11 section 8). It only reads. Whatever can hook the system can also make it lie, so
//! the answers are hints for the user and decide nothing.
#![no_std]

extern crate alloc;
#[cfg(test)]
extern crate std;

mod classify;
mod flags;
mod image;
mod source;

#[cfg(all(feature = "jni", target_os = "android"))]
mod jni;

pub use classify::*;
pub use flags::*;
pub use image::{ExecSegment, ImageResult, check_loaded, exec_segments, readable};
pub use source::scan;

use alloc::string::String;
use alloc::vec::Vec;

/// How much a finding matters, the worst last. The names are the ones in the text that Kotlin reads.
#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord)]
pub enum Level {
    /// It could not be read, which says neither good nor bad.
    Unknown,
    Ok,
    /// Common among people who use this module, such as root; only a hint.
    Info,
    /// A protection of the system is weakened.
    Warn,
    /// A debugger, an injection or an instrumentation tool is in this process, or its code was changed.
    Alert,
}

impl Level {
    pub fn code(self) -> &'static str {
        match self {
            Level::Unknown => "unknown",
            Level::Ok => "ok",
            Level::Info => "info",
            Level::Warn => "warn",
            Level::Alert => "alert",
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Check {
    pub id: &'static str,
    pub level: Level,
    /// A short note in English. It names no path of this app, no address and no value of a property.
    pub detail: String,
    /// The bits of [CATALOGUE] that this finding raises.
    pub flags: u64,
}

impl Check {
    pub fn new(id: &'static str, level: Level, detail: impl Into<String>) -> Self {
        Check { id, level, detail: detail.into(), flags: 0 }
    }

    fn flagged(mut self, flags: u64) -> Self {
        self.flags |= flags;
        self
    }
}

/// The checks of one run, every flag they raised, and those of them that trip the wire.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Report {
    pub checks: Vec<Check>,
    pub flags: u64,
    pub tripwire: u64,
}

impl Report {
    pub fn new(checks: Vec<Check>) -> Self {
        let flags = checks.iter().fold(0, |all, check| all | check.flags);
        Report { tripwire: tripwire(flags), flags, checks }
    }
}

const MAX_DETAIL: usize = 120;

/// The report as lines of four fields with tabs between them: `check, id, level, detail` for every check, and
/// `flag, NAME, class, 1 or 0` for every flag that was raised, 1 when it trips the wire. A detail cannot break a line.
pub fn encode(report: &Report) -> String {
    let mut text = String::new();
    let mut line = |fields: [&str; 4]| {
        text.push_str(&fields.join("\t"));
        text.push('\n');
    };
    for check in &report.checks {
        let detail: String = check.detail.chars().map(|it| if it.is_control() { ' ' } else { it }).take(MAX_DETAIL).collect();
        line(["check", check.id, check.level.code(), &detail]);
    }
    for flag in named(report.flags) {
        line(["flag", flag.name, flag.class.code(), if report.tripwire & flag.bit != 0 { "1" } else { "0" }]);
    }
    text
}
