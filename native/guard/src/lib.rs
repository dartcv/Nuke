//! Tells whether an APK is the one that this project signed (docs/04 section 9). It stops copies that were changed and
//! signed again; whoever builds from source or patches this library gets around it.
#![no_std]

extern crate alloc;
#[cfg(test)]
extern crate std;

mod apk;
mod rsa;
mod sha256;
mod zip;

#[cfg(all(feature = "jni", target_os = "android"))]
mod jni;

pub use sha256::Digest;
pub use zip::entry;

/// SHA-256 of the certificate that signs releases, as `apksigner verify --print-certs` shows it.
pub const CERTIFICATE: Digest = [
    0x72, 0xb6, 0x3d, 0xc6, 0x2e, 0x5d, 0xa6, 0x69, 0x7b, 0xd8, 0x24, 0x54, 0x53, 0x7e, 0x99, 0x7b, 0x27, 0x41, 0xbe, 0x47, 0x78, 0x8a,
    0x0a, 0x94, 0x4d, 0xca, 0xd6, 0xa5, 0x8d, 0xb5, 0xb3, 0x2a,
];

/// Whether `apk` is whole and signed with the key of `certificate`; the error says what is wrong.
pub fn check(apk: &[u8], certificate: &Digest) -> Result<(), &'static str> {
    apk::check(apk, certificate)
}
