//! Which processes the module enters, as HostScope.kt has it. The names come from app/host-scope.properties through
//! tools/build_native.py.

pub const PACKAGE: &str = env!("NUKE_HOST_PACKAGE");
const EXCLUDED: &str = env!("NUKE_HOST_EXCLUDED");

/// Another app may ask for a process of the same name, so the data folder has to be the host's as well.
pub fn accepts(process: &str, data_dir: &str, uid: i32) -> bool {
    is_host(process) && data_dir.rsplit('/').next() == Some(PACKAGE) && (10_000..20_000).contains(&(uid % 100_000))
}

/// The main process, or a child process with a name that is not excluded.
fn is_host(process: &str) -> bool {
    match process.strip_prefix(PACKAGE) {
        Some("") => true,
        Some(rest) => rest.strip_prefix(':').is_some_and(|child| !child.is_empty() && !EXCLUDED.split(',').any(|it| child.starts_with(it))),
        None => false,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const HOST: &str = "com.tencent.mm";
    const DATA: &str = "/data/user/0/com.tencent.mm";

    #[test]
    fn host_processes_are_accepted() {
        for child in ["", ":push", ":appbrand0", ":a:b"] {
            assert!(accepts(&std::format!("{HOST}{child}"), DATA, 10_234), "{child}");
        }
        assert!(accepts(HOST, "/data/user/10/com.tencent.mm", 1_010_234));
    }

    #[test]
    fn others_are_not() {
        for child in [":", ":isolated_process2", ":xweb_sandboxed_process_0:a.Service", "2", ".lite:push"] {
            assert!(!accepts(&std::format!("{HOST}{child}"), DATA, 10_234), "{child}");
        }
        assert!(!accepts("", DATA, 10_234));
        assert!(!accepts(HOST, "/data/user/0/com.example", 10_234));
        for uid in [1_000, 90_123, 99_001] {
            assert!(!accepts(HOST, DATA, uid), "{uid}");
        }
    }
}
