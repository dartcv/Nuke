//! Finds and unpacks entries of an APK.

use alloc::vec;
use alloc::vec::Vec;
use core::ffi::{c_char, c_int, c_uint, c_ulong, c_void};
use core::ptr::null_mut;

/// Far more than any file of the module has; a damaged size must not use up the memory.
const MAX_SIZE: usize = 64 << 20;

/// The end of central directory record.
pub struct End {
    pub position: usize,
    /// Where the central directory starts; it ends at `position`.
    pub directory: usize,
}

pub fn end(apk: &[u8]) -> Option<End> {
    let last = apk.len().checked_sub(22)?;
    let position = (last.saturating_sub(0xffff)..=last).rev().find(|&at| {
        apk[at..].starts_with(b"PK\x05\x06") && short(apk, at + 20) == Some(last - at)
    })?;
    let directory = long(apk, position + 16)?;
    (directory.checked_add(long(apk, position + 12)?)? == position).then_some(End { position, directory })
}

/// The unpacked content of the entry `name`. Meant for an APK that passed `check`.
pub fn entry(apk: &[u8], name: &str) -> Option<Vec<u8>> {
    let end = end(apk)?;
    let mut at = end.directory;
    while at < end.position {
        if !apk[at..].starts_with(b"PK\x01\x02") {
            return None;
        }
        let names = at + 46..(at + 46).checked_add(short(apk, at + 28)?)?;
        let next = names.end + short(apk, at + 30)? + short(apk, at + 32)?;
        if apk.get(names)? == name.as_bytes() {
            let (method, packed, size, local) = (short(apk, at + 10)?, long(apk, at + 20)?, long(apk, at + 24)?, long(apk, at + 42)?);
            let start = local.checked_add(30)?.checked_add(short(apk, local.checked_add(26)?)?)?.checked_add(short(apk, local + 28)?)?;
            let data = apk.get(start..start.checked_add(packed)?)?;
            return match method {
                0 if packed == size => Some(data.to_vec()),
                8 if size <= MAX_SIZE => inflate(data, size),
                _ => None,
            };
        }
        at = next;
    }
    None
}

fn short(bytes: &[u8], at: usize) -> Option<usize> {
    let it = bytes.get(at..at.checked_add(2)?)?;
    Some(usize::from(u16::from_le_bytes([it[0], it[1]])))
}

fn long(bytes: &[u8], at: usize) -> Option<usize> {
    let it = bytes.get(at..at.checked_add(4)?)?;
    Some(u32::from_le_bytes([it[0], it[1], it[2], it[3]]) as usize)
}

/// z_stream of zlib.h.
#[repr(C)]
struct Stream {
    next_in: *const u8,
    avail_in: c_uint,
    total_in: c_ulong,
    next_out: *mut u8,
    avail_out: c_uint,
    total_out: c_ulong,
    msg: *const c_char,
    state: *mut c_void,
    zalloc: *mut c_void,
    zfree: *mut c_void,
    opaque: *mut c_void,
    data_type: c_int,
    adler: c_ulong,
    reserved: c_ulong,
}

#[link(name = "z")]
unsafe extern "C" {
    fn inflateInit2_(stream: *mut Stream, window_bits: c_int, version: *const c_char, size: c_int) -> c_int;
    #[link_name = "inflate"]
    fn z_inflate(stream: *mut Stream, flush: c_int) -> c_int;
    fn inflateEnd(stream: *mut Stream) -> c_int;
}

fn inflate(data: &[u8], size: usize) -> Option<Vec<u8>> {
    const RAW: c_int = -15;
    const FINISH: c_int = 4;
    const STREAM_END: c_int = 1;
    let mut bytes = vec![0; size];
    let mut stream = Stream {
        next_in: data.as_ptr(),
        avail_in: data.len().try_into().ok()?,
        total_in: 0,
        next_out: bytes.as_mut_ptr(),
        avail_out: size.try_into().ok()?,
        total_out: 0,
        msg: null_mut(),
        state: null_mut(),
        zalloc: null_mut(),
        zfree: null_mut(),
        opaque: null_mut(),
        data_type: 0,
        adler: 0,
        reserved: 0,
    };
    // SAFETY: the stream does not move, and its sizes are those of the two buffers, which outlive it.
    let complete = unsafe {
        if inflateInit2_(&mut stream, RAW, c"1".as_ptr(), size_of::<Stream>() as c_int) != 0 {
            return None;
        }
        let result = z_inflate(&mut stream, FINISH);
        inflateEnd(&mut stream);
        result == STREAM_END && stream.avail_out == 0
    };
    complete.then_some(bytes)
}
