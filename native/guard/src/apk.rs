//! APK Signature Scheme v2: https://source.android.com/docs/security/features/apksigning/v2

use crate::sha256::{Digest, sha256};
use crate::{rsa, zip};
use alloc::vec::Vec;

const MAGIC: &[u8] = b"APK Sig Block 42";
const V2: u32 = 0x7109_871a;
/// RSASSA-PKCS1-v1_5 with SHA-256, over SHA-256 digests of chunks. It is what apksigner uses for a key of 2048 bits.
const ALGORITHM: u32 = 0x0103;
const CHUNK: usize = 1 << 20;

type Result<T> = core::result::Result<T, &'static str>;

pub fn check(apk: &[u8], certificate: &Digest) -> Result<()> {
    let end = zip::end(apk).ok_or("not an APK")?;
    let block = signing_block(apk, end.directory).ok_or("not signed")?;
    let mut signers = Reader(Reader(find(&apk[block..end.directory], V2).ok_or("no v2 signature")?).prefixed()?);
    let mut signer = Reader(signers.prefixed()?);
    if !signers.0.is_empty() {
        return Err("several signers");
    }
    let signed = signer.prefixed()?;
    let signatures = signer.prefixed()?;
    let key = signer.prefixed()?;

    let mut data = Reader(signed);
    let digests = data.prefixed()?;
    let signing = Reader(data.prefixed()?).prefixed()?;
    if sha256(&[signing]) != *certificate {
        return Err("another certificate");
    }
    // The certificate is known by now, so the key inside of it can be trusted.
    if key.is_empty() || !signing.windows(key.len()).any(|it| it == key) {
        return Err("another key");
    }
    if !rsa::verify(key, &sha256(&[signed]), by_algorithm(signatures)?) {
        return Err("a wrong signature");
    }
    if by_algorithm(digests)? != content(apk, block, end.directory, end.position) {
        return Err("changed content");
    }
    Ok(())
}

/// Where the signing block before the central directory starts.
fn signing_block(apk: &[u8], directory: usize) -> Option<usize> {
    let footer = apk.get(directory.checked_sub(24)?..directory)?;
    if &footer[8..] != MAGIC {
        return None;
    }
    let size = usize::try_from(u64::from_le_bytes(footer[..8].try_into().ok()?)).ok()?;
    let start = directory.checked_sub(size.checked_add(8)?)?;
    (size >= 24 && apk[start..start + 8] == footer[..8]).then_some(start)
}

/// The value of `id` in a signing block.
fn find(block: &[u8], id: u32) -> Option<&[u8]> {
    let mut pairs = &block[8..block.len() - 24];
    while !pairs.is_empty() {
        let size = usize::try_from(u64::from_le_bytes(pairs.get(..8)?.try_into().ok()?)).ok()?;
        let pair = pairs.get(8..size.checked_add(8)?)?;
        if pair.get(..4)? == id.to_le_bytes() {
            return Some(&pair[4..]);
        }
        pairs = &pairs[size + 8..];
    }
    None
}

/// The bytes that belong to ALGORITHM in a list of digests or signatures.
fn by_algorithm(list: &[u8]) -> Result<&[u8]> {
    let mut list = Reader(list);
    while !list.0.is_empty() {
        let mut item = Reader(list.prefixed()?);
        if item.number()? == ALGORITHM {
            return item.prefixed();
        }
    }
    Err("another algorithm")
}

/// The digest of everything but the signing block.
fn content(apk: &[u8], block: usize, directory: usize, end: usize) -> Digest {
    // Signed as if the central directory began where the signing block does.
    let mut tail = apk[end..].to_vec();
    tail[16..20].copy_from_slice(&(block as u32).to_le_bytes());
    let mut digests = Vec::new();
    let mut count = 0u32;
    for chunk in [&apk[..block], &apk[directory..end], &tail].into_iter().flat_map(|it| it.chunks(CHUNK)) {
        digests.extend_from_slice(&sha256(&[&[0xa5], &(chunk.len() as u32).to_le_bytes(), chunk]));
        count += 1;
    }
    sha256(&[&[0x5a], &count.to_le_bytes(), &digests])
}

struct Reader<'a>(&'a [u8]);

impl<'a> Reader<'a> {
    fn take(&mut self, count: usize) -> Result<&'a [u8]> {
        let (taken, rest) = self.0.split_at_checked(count).ok_or("a damaged signature")?;
        self.0 = rest;
        Ok(taken)
    }

    fn number(&mut self) -> Result<u32> {
        self.take(4).map(|it| u32::from_le_bytes([it[0], it[1], it[2], it[3]]))
    }

    fn prefixed(&mut self) -> Result<&'a [u8]> {
        let size = self.number()?;
        self.take(size as usize)
    }
}
