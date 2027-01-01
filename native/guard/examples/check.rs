//! Runs the guard on a finished release APK, and on damaged copies of it: `cargo run --example check -- APK`.

use nuke_guard::{CERTIFICATE, check};

fn main() {
    let path = std::env::args().nth(1).expect("Usage: check APK");
    let mut apk = std::fs::read(&path).expect("the APK cannot be read");
    if let Err(problem) = check(&apk, &CERTIFICATE) {
        eprintln!("{path} would refuse to run: {problem}. Releases need the project's own key (native/guard/src/lib.rs)");
        std::process::exit(1);
    }
    for part in 0..16 {
        let at = apk.len() / 16 * part + 50;
        // The signing block has padding and other schemes' signatures, which v2 does not cover.
        apk[at] ^= 1;
        let result = check(&apk, &CERTIFICATE);
        apk[at] ^= 1;
        println!("a change at {at}: {result:?}");
        if result.is_ok() && !in_signing_block(&apk, at) {
            eprintln!("{path} still passes with a change at {at}");
            std::process::exit(1);
        }
    }
}

fn in_signing_block(apk: &[u8], at: usize) -> bool {
    let footer = apk.windows(16).rposition(|it| it == b"APK Sig Block 42").expect("a signing block");
    let size = u64::from_le_bytes(apk[footer - 8..footer].try_into().unwrap()) as usize;
    (footer + 16 - size - 8..footer + 16).contains(&at)
}
