//! sample.apk was signed by apksigner with a throwaway key.

use nuke_guard::{CERTIFICATE, Digest, check, entry};

const APK: &[u8] = include_bytes!("sample.apk");
const KEY: Digest = [
    0xe5, 0x03, 0xa8, 0x8d, 0x05, 0x54, 0x71, 0xc0, 0xc3, 0x71, 0x54, 0xb7, 0x02, 0xd5, 0x23, 0x89, 0xdf, 0x92, 0x27, 0x20, 0x6d, 0xe1,
    0xcf, 0x85, 0x3c, 0xef, 0xa5, 0x43, 0x04, 0xe7, 0x4c, 0xfb,
];

fn find(bytes: &[u8]) -> usize {
    APK.windows(bytes.len()).position(|it| it == bytes).unwrap()
}

fn block() -> std::ops::Range<usize> {
    let magic = find(b"APK Sig Block 42");
    let size = u64::from_le_bytes(APK[magic - 8..magic].try_into().unwrap()) as usize;
    magic + 16 - size - 8..magic + 16
}

#[test]
fn accepts_what_apksigner_signed() {
    assert_eq!(check(APK, &KEY), Ok(()));
}

#[test]
fn refuses_another_certificate() {
    assert_eq!(check(APK, &CERTIFICATE), Err("another certificate"));
}

#[test]
fn refuses_any_change_outside_of_the_signing_block() {
    let block = block();
    let mut apk = APK.to_vec();
    for at in (0..APK.len()).filter(|it| !block.contains(it)) {
        apk[at] ^= 1;
        assert!(check(&apk, &KEY).is_err(), "a change at {at}");
        apk[at] ^= 1;
    }
}

/// Every byte of the v2 signature counts, up to the end of the key.
#[test]
fn refuses_any_change_of_the_signature() {
    let mut apk = APK.to_vec();
    let start = find(&0x7109_871au32.to_le_bytes());
    let size = u64::from_le_bytes(APK[start - 8..start].try_into().unwrap()) as usize;
    for at in start..start + size {
        apk[at] ^= 1;
        assert!(check(&apk, &KEY).is_err(), "a change at {at}");
        apk[at] ^= 1;
    }
}

#[test]
fn refuses_an_apk_without_a_signature() {
    let block = block();
    let mut apk = [&APK[..block.start], &APK[block.end..]].concat();
    let end = apk.len() - 22;
    apk[end + 16..end + 20].copy_from_slice(&(block.start as u32).to_le_bytes());
    assert_eq!(check(&apk, &KEY), Err("not signed"));
}

#[test]
fn survives_cut_files() {
    for length in 0..APK.len() {
        assert!(check(&APK[..length], &KEY).is_err());
        assert!(check(&APK[length + 1..], &KEY).is_err());
    }
}

#[test]
fn unpacks_entries() {
    assert_eq!(entry(APK, "classes.dex").unwrap(), [b"dex\n".as_slice(), &b"code".repeat(500)].concat());
    assert_eq!(entry(APK, "lib/arm64-v8a/libdexkit.so").unwrap(), b"\x7fELFso");
    assert_eq!(entry(APK, "classes2.dex"), None);
}
