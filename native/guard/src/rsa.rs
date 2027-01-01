//! RSASSA-PKCS1-v1_5 with SHA-256, for keys of 2048 bits with the exponent 65537. Only public values, so timing tells nothing.

use crate::sha256::Digest;

const WORDS: usize = 32;
const BYTES: usize = WORDS * 8;
type Number = [u64; WORDS];

/// A SubjectPublicKeyInfo up to the modulus, and what follows it.
const HEAD: [u8; 33] = [
    0x30, 0x82, 0x01, 0x22, 0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86, 0x48, 0x86, 0xf7, 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00, 0x03, 0x82, 0x01,
    0x0f, 0x00, 0x30, 0x82, 0x01, 0x0a, 0x02, 0x82, 0x01, 0x01, 0x00,
];
const TAIL: [u8; 5] = [0x02, 0x03, 0x01, 0x00, 0x01];

/// The DER header of a SHA-256 DigestInfo.
const DIGEST_INFO: [u8; 19] =
    [0x30, 0x31, 0x30, 0x0d, 0x06, 0x09, 0x60, 0x86, 0x48, 0x01, 0x65, 0x03, 0x04, 0x02, 0x01, 0x05, 0x00, 0x04, 0x20];

/// Whether `signature` is that of `digest` under `key`, a SubjectPublicKeyInfo. Any other kind of key is refused.
pub fn verify(key: &[u8], digest: &Digest, signature: &[u8]) -> bool {
    let Some(modulus) = key.strip_prefix(&HEAD).and_then(|it| it.strip_suffix(&TAIL)) else { return false };
    let (Some(n), Some(s)) = (number(modulus), number(signature)) else { return false };
    if n[0] & 1 == 0 || n[WORDS - 1] >> 63 == 0 || !less(&s, &n) {
        return false;
    }
    let mut padded = [0xff; BYTES];
    padded[0] = 0;
    padded[1] = 1;
    let info = BYTES - 32 - DIGEST_INFO.len();
    padded[info - 1] = 0;
    padded[info..BYTES - 32].copy_from_slice(&DIGEST_INFO);
    padded[BYTES - 32..].copy_from_slice(digest);
    number(&padded) == Some(power(&s, &n))
}

fn number(big_endian: &[u8]) -> Option<Number> {
    if big_endian.len() != BYTES {
        return None;
    }
    let mut number = [0; WORDS];
    for (word, bytes) in number.iter_mut().zip(big_endian.rchunks_exact(8)) {
        *word = u64::from_be_bytes(bytes.try_into().ok()?);
    }
    Some(number)
}

fn less(a: &Number, b: &Number) -> bool {
    a.iter().rev().lt(b.iter().rev())
}

fn subtract(a: &mut Number, b: &Number) {
    let mut borrow = false;
    for (x, y) in a.iter_mut().zip(b) {
        let (value, first) = x.overflowing_sub(*y);
        let (value, second) = value.overflowing_sub(u64::from(borrow));
        *x = value;
        borrow = first || second;
    }
}

/// s^65537 mod n.
fn power(s: &Number, n: &Number) -> Number {
    // -n^-1 mod 2^64, by Newton's method.
    let mut inverse = 1u64;
    for _ in 0..6 {
        inverse = inverse.wrapping_mul(2u64.wrapping_sub(n[0].wrapping_mul(inverse)));
    }
    let factor = inverse.wrapping_neg();

    // R^2 mod n with R = 2^2048.
    let mut square = [0; WORDS];
    square[0] = 1;
    for _ in 0..BYTES * 8 * 2 {
        let mut carry = 0;
        for word in &mut square {
            let next = *word >> 63;
            *word = *word << 1 | carry;
            carry = next;
        }
        if carry == 1 || !less(&square, n) {
            subtract(&mut square, n);
        }
    }
    let base = multiply(s, &square, n, factor);
    let mut result = base;
    for _ in 0..16 {
        result = multiply(&result, &result, n, factor);
    }
    // Multiplying by s itself, not by its Montgomery form, also takes the result out of that form.
    multiply(&result, s, n, factor)
}

/// The Montgomery product a * b / R mod n.
fn multiply(a: &Number, b: &Number, n: &Number, factor: u64) -> Number {
    let wide = |a: u64, b: u64, c: u64, d: u64| {
        let value = u128::from(a) * u128::from(b) + u128::from(c) + u128::from(d);
        (value as u64, (value >> 64) as u64)
    };
    let mut t = [0u64; WORDS + 2];
    for word in b {
        let mut carry = 0;
        for j in 0..WORDS {
            (t[j], carry) = wide(a[j], *word, t[j], carry);
        }
        (t[WORDS], t[WORDS + 1]) = wide(1, t[WORDS], carry, 0);
        let m = t[0].wrapping_mul(factor);
        (_, carry) = wide(m, n[0], t[0], 0);
        for j in 1..WORDS {
            (t[j - 1], carry) = wide(m, n[j], t[j], carry);
        }
        let (low, high) = wide(1, t[WORDS], carry, 0);
        t[WORDS - 1] = low;
        t[WORDS] = t[WORDS + 1] + high;
    }
    let mut result = [0; WORDS];
    result.copy_from_slice(&t[..WORDS]);
    if t[WORDS] != 0 || !less(&result, n) {
        subtract(&mut result, n);
    }
    result
}
