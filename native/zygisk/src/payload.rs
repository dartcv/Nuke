//! Reads the module's files into memory while the process may still do so.

use crate::sys::{self, Errno, Fd};
use alloc::borrow::ToOwned;
use alloc::format;
use alloc::string::String;
use alloc::vec::Vec;

const MAX_DEX_FILES: usize = 128;
const MAX_BYTES: u64 = 64 << 20;

/// Fixed rather than listed: a file that somebody else put into the folder is not loaded.
const LIBRARIES: [&str; 1] = ["libdexkit.so"];

pub struct Named {
    pub name: &'static str,
    pub bytes: Vec<u8>,
}

pub struct Payload {
    pub dex: Vec<Vec<u8>>,
    /// The APK and the native libraries, which the host's process needs as files.
    pub files: Vec<Named>,
}

pub fn read(module_dir: &Fd) -> Result<Payload, String> {
    let mut left = MAX_BYTES;
    let mut dex = Vec::new();
    loop {
        let name = if dex.is_empty() { "payload/classes.dex".to_owned() } else { format!("payload/classes{}.dex", dex.len() + 1) };
        match read_file(module_dir, &name, b"dex\n", &mut left)? {
            Some(_) if dex.len() == MAX_DEX_FILES => return Err(format!("{name}: too many")),
            Some(bytes) => dex.push(bytes),
            None if dex.is_empty() => return Err(format!("{name}: missing")),
            None => break,
        }
    }
    let mut files = Vec::new();
    let mut need = |name: &'static str, path: String, magic: &[u8]| {
        let bytes = read_file(module_dir, &path, magic, &mut left)?.ok_or_else(|| format!("{path}: missing"))?;
        files.push(Named { name, bytes });
        Ok::<_, String>(())
    };
    need("module.apk", "payload/module.apk".to_owned(), b"PK\x03\x04")?;
    for name in LIBRARIES {
        need(name, format!("natives/{name}"), b"\x7fELF")?;
    }
    Ok(Payload { dex, files })
}

/// Whether the APK is the project's own and the other files are those inside of it: a root manager's installer checks
/// neither, and it is the unpacked files that run.
#[cfg(feature = "verify")]
pub fn verify(payload: &Payload, certificate: &nuke_guard::Digest) -> Result<(), String> {
    let file = |name: &str| payload.files.iter().find(|it| it.name == name).map(|it| it.bytes.as_slice());
    let apk = file("module.apk").ok_or("signature: no APK")?;
    nuke_guard::check(apk, certificate).map_err(|error| format!("signature: {error}"))?;
    let same = |entry: &str, bytes: &[u8]| match nuke_guard::entry(apk, entry) {
        Some(it) if it == bytes => Ok(()),
        _ => Err(format!("signature: {entry} is not the APK's")),
    };
    for (index, dex) in payload.dex.iter().enumerate() {
        same(&if index == 0 { "classes.dex".to_owned() } else { format!("classes{}.dex", index + 1) }, dex)?;
    }
    for name in LIBRARIES {
        same(&format!("lib/arm64-v8a/{name}"), file(name).unwrap_or_default())?;
    }
    Ok(())
}

/// None when there is no such file.
fn read_file(dir: &Fd, path: &str, magic: &[u8], left: &mut u64) -> Result<Option<Vec<u8>>, String> {
    let fail = |error: Errno| format!("{path}: {error}");
    let file = match sys::open_at(dir, path) {
        Err(Errno(libc::ENOENT)) => return Ok(None),
        result => result.map_err(fail)?,
    };
    let size = sys::file_size(&file).map_err(fail)?.ok_or_else(|| format!("{path}: not a regular file"))?;
    if size > *left {
        return Err(format!("{path}: too large"));
    }
    let bytes = sys::read(&file, size as usize).map_err(fail)?;
    if bytes.len() as u64 != size || !bytes.starts_with(magic) {
        return Err(format!("{path}: damaged"));
    }
    *left -= size;
    Ok(Some(bytes))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::artifacts::tests::Temp;
    use std::fs::File;
    use std::os::fd::IntoRawFd;

    fn module() -> Temp {
        let dir = Temp::new();
        dir.write("payload/classes.dex", b"dex\n1");
        dir.write("payload/classes2.dex", b"dex\n2");
        dir.write("payload/module.apk", b"PK\x03\x04apk");
        dir.write("natives/libdexkit.so", b"\x7fELFso");
        dir
    }

    fn read(dir: &Temp) -> Result<Payload, String> {
        super::read(&Fd(File::open(&dir.0).unwrap().into_raw_fd()))
    }

    fn problem(dir: &Temp) -> String {
        read(dir).err().expect("an error")
    }

    #[test]
    fn everything_is_read_in_order() {
        let payload = read(&module()).unwrap();
        assert_eq!(payload.dex, [b"dex\n1", b"dex\n2"]);
        let files: Vec<_> = payload.files.iter().map(|it| (it.name, it.bytes.as_slice())).collect();
        assert_eq!(files, [("module.apk", b"PK\x03\x04apk".as_slice()), ("libdexkit.so", b"\x7fELFso")]);
    }

    #[cfg(feature = "verify")]
    #[test]
    fn only_the_files_of_the_signed_apk_pass() {
        let apk = include_bytes!("../../guard/tests/sample.apk");
        let certificate = [
            0xe5, 0x03, 0xa8, 0x8d, 0x05, 0x54, 0x71, 0xc0, 0xc3, 0x71, 0x54, 0xb7, 0x02, 0xd5, 0x23, 0x89, 0xdf, 0x92, 0x27, 0x20,
            0x6d, 0xe1, 0xcf, 0x85, 0x3c, 0xef, 0xa5, 0x43, 0x04, 0xe7, 0x4c, 0xfb,
        ];
        let dir = Temp::new();
        dir.write("payload/module.apk", apk);
        dir.write("payload/classes.dex", &[b"dex\n".as_slice(), &b"code".repeat(500)].concat());
        dir.write("natives/libdexkit.so", b"\x7fELFso");
        assert_eq!(verify(&read(&dir).unwrap(), &certificate), Ok(()));
        assert_eq!(verify(&read(&dir).unwrap(), &nuke_guard::CERTIFICATE), Err("signature: another certificate".into()));

        dir.write("payload/classes2.dex", b"dex\nmore");
        assert_eq!(verify(&read(&dir).unwrap(), &certificate), Err("signature: classes2.dex is not the APK's".into()));
        std::fs::remove_file(dir.0.join("payload/classes2.dex")).unwrap();
        dir.write("natives/libdexkit.so", b"\x7fELFxx");
        assert_eq!(verify(&read(&dir).unwrap(), &certificate), Err("signature: lib/arm64-v8a/libdexkit.so is not the APK's".into()));
        dir.write("payload/classes.dex", b"dex\nother");
        assert_eq!(verify(&read(&dir).unwrap(), &certificate), Err("signature: classes.dex is not the APK's".into()));
    }

    #[test]
    fn missing_files_are_named() {
        for name in ["payload/classes.dex", "payload/module.apk", "natives/libdexkit.so"] {
            let dir = module();
            std::fs::remove_file(dir.0.join(name)).unwrap();
            assert_eq!(problem(&dir), format!("{name}: missing"));
        }
    }

    #[test]
    fn damaged_files_are_refused() {
        for name in ["payload/classes2.dex", "payload/module.apk", "natives/libdexkit.so"] {
            let dir = module();
            dir.write(name, b"");
            assert_eq!(problem(&dir), format!("{name}: damaged"));
        }
    }

    #[test]
    fn links_and_folders_are_refused() {
        let dir = module();
        std::fs::remove_file(dir.0.join("payload/classes2.dex")).unwrap();
        std::os::unix::fs::symlink("classes.dex", dir.0.join("payload/classes2.dex")).unwrap();
        assert!(problem(&dir).starts_with("payload/classes2.dex: "));
        std::fs::remove_file(dir.0.join("payload/classes2.dex")).unwrap();
        std::fs::create_dir(dir.0.join("payload/classes2.dex")).unwrap();
        assert_eq!(problem(&dir), "payload/classes2.dex: not a regular file");
    }

    #[test]
    fn the_limit_counts_for_all_files() {
        let dir = module();
        for name in ["payload/classes.dex", "payload/classes2.dex"] {
            File::options().write(true).open(dir.0.join(name)).unwrap().set_len(MAX_BYTES / 2 + 1).unwrap();
        }
        assert_eq!(problem(&dir), "payload/classes2.dex: too large");
    }
}
