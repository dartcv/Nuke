//! Hands the APK and the native libraries to the host's process as files in its own code_cache.

use crate::payload::Named;
use crate::sys::{self, Errno};
use alloc::format;
use alloc::string::String;

const PREFIX: &str = "nuke-";

/// Returns the folder, which is named after the content, so another build never finds old files.
pub fn install(data_dir: &str, files: &[Named]) -> Result<String, Errno> {
    let cache = format!("{data_dir}/code_cache");
    let name = format!("{PREFIX}{:016x}", digest(files));
    let dir = format!("{cache}/{name}");
    sys::create_dir(&cache)?;
    sys::create_dir(&dir)?;
    for file in files {
        let path = format!("{dir}/{}", file.name);
        if sys::size_of(&path) == Some(file.bytes.len() as u64) {
            continue;
        }
        // Renamed when complete: the host's other process may be starting, too.
        let part = format!("{path}.{}", sys::process_id());
        // Read-only: Android 17 loads no other libraries into apps that target it.
        sys::write(&part, &file.bytes, 0o400).and_then(|()| sys::rename(&part, &path)).inspect_err(|_| sys::remove(&part))?;
    }
    for name in sys::list(&dir) {
        // A process that was ended while it wrote.
        let writer = files.iter().find_map(|it| name.strip_prefix(it.name)?.strip_prefix('.')?.parse().ok());
        if writer.is_some_and(|it| !sys::is_running(it)) {
            sys::remove(&format!("{dir}/{name}"));
        }
    }
    for other in sys::list(&cache) {
        if other != name && other.starts_with(PREFIX) {
            sys::remove(&format!("{cache}/{other}"));
        }
    }
    Ok(dir)
}

/// FNV-1a. It tells builds apart and protects against nothing: the host could change the files in any case.
fn digest(files: &[Named]) -> u64 {
    let mut hash = 0xcbf2_9ce4_8422_2325;
    for file in files {
        for part in [file.name.as_bytes(), &(file.bytes.len() as u64).to_le_bytes(), &file.bytes] {
            for byte in part {
                hash = (hash ^ u64::from(*byte)).wrapping_mul(0x0100_0000_01b3);
            }
        }
    }
    hash
}

#[cfg(test)]
pub mod tests {
    use super::*;
    use std::fs;
    use std::path::PathBuf;
    use std::sync::atomic::{AtomicU32, Ordering};

    /// A folder that goes away with the test.
    pub struct Temp(pub PathBuf);

    impl Temp {
        pub fn new() -> Self {
            static NEXT: AtomicU32 = AtomicU32::new(0);
            let name = format!("nuke-zygisk-{}-{}", std::process::id(), NEXT.fetch_add(1, Ordering::Relaxed));
            let dir = std::env::temp_dir().join(name);
            fs::create_dir(&dir).unwrap();
            Temp(dir)
        }

        pub fn write(&self, name: &str, bytes: &[u8]) {
            let path = self.0.join(name);
            fs::create_dir_all(path.parent().unwrap()).unwrap();
            fs::write(path, bytes).unwrap();
        }
    }

    impl Drop for Temp {
        fn drop(&mut self) {
            let _ = fs::remove_dir_all(&self.0);
        }
    }

    fn files(content: &[u8]) -> Vec<Named> {
        vec![Named { name: "module.apk", bytes: content.to_vec() }, Named { name: "libdexkit.so", bytes: b"so".to_vec() }]
    }

    fn install(dir: &Temp, content: &[u8]) -> PathBuf {
        super::install(dir.0.to_str().unwrap(), &files(content)).unwrap().into()
    }

    #[test]
    fn files_are_written() {
        let data = Temp::new();
        let dir = install(&data, b"apk");
        let name = dir.file_name().unwrap().to_str().unwrap();
        assert_eq!(name.len(), PREFIX.len() + 16);
        assert_eq!(fs::read(dir.join("module.apk")).unwrap(), b"apk");
        assert_eq!(fs::read(dir.join("libdexkit.so")).unwrap(), b"so");
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 2);
    }

    #[test]
    fn complete_files_stay_and_others_are_replaced() {
        let data = Temp::new();
        let dir = install(&data, b"apk");
        for (name, bytes) in [("module.apk", b"APK".as_slice()), ("libdexkit.so", b"s")] {
            fs::remove_file(dir.join(name)).unwrap();
            fs::write(dir.join(name), bytes).unwrap();
        }
        assert_eq!(install(&data, b"apk"), dir);
        assert_eq!(fs::read(dir.join("module.apk")).unwrap(), b"APK");
        assert_eq!(fs::read(dir.join("libdexkit.so")).unwrap(), b"so");
    }

    #[test]
    fn another_build_replaces_the_folder() {
        let data = Temp::new();
        data.write("code_cache/other/file", b"");
        let old = install(&data, b"apk");
        let new = install(&data, b"apl");
        assert_ne!(old, new);
        assert!(!old.exists(), "the old folder is gone");
        assert!(data.0.join("code_cache/other/file").exists());
    }

    #[test]
    fn files_are_read_only() {
        use std::os::unix::fs::PermissionsExt;
        let data = Temp::new();
        let dir = install(&data, b"apk");
        assert_eq!(fs::metadata(dir.join("libdexkit.so")).unwrap().permissions().mode() & 0o777, 0o400);
    }

    #[test]
    fn leftovers_of_ended_processes_go() {
        let data = Temp::new();
        let dir = install(&data, b"apk");
        let mut ended = std::process::Command::new("true").spawn().unwrap();
        ended.wait().unwrap();
        let (old, active) = (dir.join(format!("module.apk.{}", ended.id())), dir.join("module.apk.1"));
        fs::write(&old, b"").unwrap();
        fs::write(&active, b"").unwrap();
        install(&data, b"apk");
        assert!(!old.exists());
        assert!(active.exists());
    }

    #[test]
    fn a_folder_that_cannot_be_written_is_an_error() {
        let data = Temp::new();
        data.write("code_cache", b"");
        assert!(super::install(data.0.to_str().unwrap(), &files(b"apk")).is_err());
    }
}
