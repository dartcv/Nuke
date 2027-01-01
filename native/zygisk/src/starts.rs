//! Stops the module when starting it ends the process again and again. Safe mode cannot: it counts only from the moment
//! that the host's Application exists, and preparing ART for Hooks comes before.

use crate::sys;
use alloc::format;
use alloc::string::String;
use alloc::vec;

const MAX: u64 = 3;

/// Counts a start that has begun. The file has a byte for each start that did not get further; ZygiskBootstrap.kt deletes
/// it when the host's Application was created. It lies next to the artifacts, so another build starts from zero.
pub struct Start(String);

impl Start {
    /// None after too many starts that did not get further.
    pub fn begin(dir: &str, process: &str) -> Option<Self> {
        let path = format!("{dir}/starts-{process}");
        let count = sys::size_of(&path).unwrap_or(0);
        if count >= MAX {
            return None;
        }
        // When it cannot be written, the module starts without this protection.
        let _ = sys::write(&path, &vec![b'x'; count as usize + 1], 0o600);
        Some(Start(path))
    }

    /// The entry gave up by itself, so the process goes on.
    pub fn finish(self) {
        sys::remove(&self.0);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::artifacts::tests::Temp;

    #[test]
    fn three_crashes_are_enough() {
        let dir = Temp::new();
        let path = dir.0.to_str().unwrap();
        for _ in 0..3 {
            assert!(Start::begin(path, "a").is_some());
        }
        assert!(Start::begin(path, "a").is_none());
        assert!(Start::begin(path, "a").is_none());
        assert!(Start::begin(path, "a:push").is_some(), "each process counts for itself");
        std::fs::remove_file(dir.0.join("starts-a")).unwrap();
        assert!(Start::begin(path, "a").is_some());
    }

    #[test]
    fn a_finished_start_does_not_count() {
        let dir = Temp::new();
        for _ in 0..5 {
            Start::begin(dir.0.to_str().unwrap(), "a").unwrap().finish();
        }
    }
}
