//! Whether the code of a loaded library is still the code in its file. An inline hook or a patch makes the two differ.

use alloc::string::String;
use alloc::vec::Vec;
use core::ffi::{CStr, c_int, c_void};
use core::slice;

const HEADER: usize = 64;
const PROGRAM_HEADER: usize = 56;
const PT_LOAD: u32 = 1;
const PF_X: u32 = 1;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum ImageResult {
    Match,
    Mismatch,
    /// It is loaded, but its file or its memory cannot be read.
    Unavailable,
    NotLoaded,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct ExecSegment {
    pub offset: u64,
    pub vaddr: u64,
    pub filesz: u64,
}

fn number<const N: usize>(bytes: &[u8], offset: usize) -> Option<[u8; N]> {
    bytes.get(offset..offset.checked_add(N)?)?.try_into().ok()
}

fn u16_at(bytes: &[u8], offset: usize) -> Option<usize> {
    Some(u16::from_le_bytes(number(bytes, offset)?).into())
}

fn u32_at(bytes: &[u8], offset: usize) -> Option<u32> {
    Some(u32::from_le_bytes(number(bytes, offset)?))
}

fn u64_at(bytes: &[u8], offset: usize) -> Option<u64> {
    Some(u64::from_le_bytes(number(bytes, offset)?))
}

/// The executable segments of a little-endian 64-bit ELF file. None for anything else, for a damaged one, and for one that has
/// no such segment.
pub fn exec_segments(elf: &[u8]) -> Option<Vec<ExecSegment>> {
    let header = elf.get(..HEADER)?;
    if !header.starts_with(b"\x7fELF\x02\x01") {
        return None;
    }
    let table = usize::try_from(u64_at(header, 0x20)?).ok()?;
    let (size, count) = (u16_at(header, 0x36)?, u16_at(header, 0x38)?);
    if size < PROGRAM_HEADER {
        return None;
    }
    let mut segments = Vec::new();
    for entry in elf.get(table..table.checked_add(size * count)?)?.chunks_exact(size) {
        if u32_at(entry, 0)? != PT_LOAD || u32_at(entry, 4)? & PF_X == 0 {
            continue;
        }
        let segment = ExecSegment { offset: u64_at(entry, 8)?, vaddr: u64_at(entry, 16)?, filesz: u64_at(entry, 32)? };
        if segment.filesz == 0 || segment.offset.checked_add(segment.filesz)? > elf.len() as u64 {
            return None;
        }
        segments.push(segment);
    }
    (!segments.is_empty()).then_some(segments)
}

struct Mapping<'a> {
    start: u64,
    end: u64,
    permissions: &'a str,
    offset: u64,
}

fn mappings(maps: &str) -> impl Iterator<Item = Mapping<'_>> {
    maps.lines().filter_map(|line| {
        let mut fields = line.split_ascii_whitespace();
        let (start, end) = fields.next()?.split_once('-')?;
        let hex = |text| u64::from_str_radix(text, 16).ok();
        Some(Mapping { start: hex(start)?, end: hex(end)?, permissions: fields.next()?, offset: hex(fields.next()?)? })
    })
}

/// Whether the map says that every byte of `start..end` may be read. Some systems map their code as executable only, and
/// reading it would end the process.
pub fn readable(maps: &str, start: u64, end: u64) -> bool {
    let ranges: Vec<_> = mappings(maps).filter(|it| it.permissions.starts_with('r')).collect();
    let mut cursor = start;
    while cursor < end {
        match ranges.iter().find(|it| it.start <= cursor && cursor < it.end) {
            Some(range) => cursor = range.end,
            None => return false,
        }
    }
    true
}

struct Loaded {
    base: u64,
    path: String,
    segments: Vec<ExecSegment>,
}

unsafe extern "C" fn collect(info: *mut libc::dl_phdr_info, _: usize, data: *mut c_void) -> c_int {
    // SAFETY: the linker hands over a valid entry during the call, and data is the Vec that `loaded` lends.
    unsafe {
        let info = &*info;
        if !info.dlpi_name.is_null() && !info.dlpi_phdr.is_null() {
            let headers = slice::from_raw_parts(info.dlpi_phdr, info.dlpi_phnum.into());
            (*data.cast::<Vec<Loaded>>()).push(Loaded {
                base: info.dlpi_addr,
                path: CStr::from_ptr(info.dlpi_name).to_string_lossy().into_owned(),
                segments: headers
                    .iter()
                    .filter(|it| it.p_type == PT_LOAD && it.p_flags & PF_X != 0 && it.p_filesz != 0)
                    .map(|it| ExecSegment { offset: it.p_offset, vaddr: it.p_vaddr, filesz: it.p_filesz })
                    .collect(),
            });
        }
    }
    0
}

fn loaded() -> Vec<Loaded> {
    let mut images: Vec<Loaded> = Vec::new();
    // SAFETY: the callback fits the Vec, which outlives the call.
    unsafe { libc::dl_iterate_phdr(Some(collect), (&raw mut images).cast()) };
    images
}

/// None when something cannot be read.
fn compare(image: &Loaded, maps: &str) -> Option<bool> {
    // A library that was not unpacked is loaded from inside of its APK, and the map tells where it starts there.
    let (file, start) = match image.path.split_once("!/") {
        Some((apk, _)) => (apk, mappings(maps).find(|it| it.start <= image.base && image.base < it.end)?.offset),
        None => (image.path.as_str(), 0),
    };
    crate::source::with_file(file, |bytes| {
        let elf = bytes.get(usize::try_from(start).ok()?..)?;
        let segments = exec_segments(elf)?;
        if segments != image.segments {
            return Some(false);
        }
        for segment in segments {
            let address = image.base.checked_add(segment.vaddr)?;
            if !readable(maps, address, address.checked_add(segment.filesz)?) {
                return None;
            }
            let (offset, size) = (segment.offset as usize, segment.filesz as usize);
            // SAFETY: the map just said that this memory may be read, and a library stays loaded.
            let memory = unsafe { slice::from_raw_parts(address as *const u8, size) };
            if memory != &elf[offset..offset + size] {
                return Some(false);
            }
        }
        Some(true)
    })?
}

/// Compares the code of the loaded library called `name` with its file. `maps` is /proc/self/maps.
pub fn check_loaded(name: &str, maps: Option<&str>) -> ImageResult {
    let results = loaded().into_iter().filter(|it| it.path.rsplit('/').next() == Some(name)).map(|it| {
        match maps.and_then(|maps| compare(&it, maps)) {
            Some(true) => ImageResult::Match,
            Some(false) => ImageResult::Mismatch,
            None => ImageResult::Unavailable,
        }
    });
    // The worst counts when there are several.
    results.fold(ImageResult::NotLoaded, |all, one| match (all, one) {
        (ImageResult::Mismatch, _) | (_, ImageResult::Mismatch) => ImageResult::Mismatch,
        (ImageResult::Unavailable, _) | (_, ImageResult::Unavailable) => ImageResult::Unavailable,
        _ => ImageResult::Match,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{env, format, fs, process};

    /// Android loads a library that was not unpacked from inside of its APK; glibc cannot, so this pretends that libc was.
    #[test]
    fn a_library_inside_of_an_apk_is_compared_with_its_place_there() {
        let mut libc = loaded().into_iter().find(|it| it.path.ends_with("/libc.so.6")).unwrap();
        let mut apk = [&[0u8; 0x3000][..], &fs::read(&libc.path).unwrap()].concat();
        let file = env::temp_dir().join(format!("nuke-risk-{}.apk", process::id()));
        fs::write(&file, &apk).unwrap();
        libc.path = format!("{}!/lib/arm64-v8a/libc.so.6", file.display());
        let first = format!("{:x}-", libc.base);
        let maps = fs::read_to_string("/proc/self/maps").unwrap();
        let maps: Vec<String> =
            maps.lines().map(|it| if it.starts_with(&first) { it.replacen(" 00000000 ", " 00003000 ", 1) } else { it.into() }).collect();
        let maps = maps.join("\n");
        assert_eq!(compare(&libc, &maps), Some(true));

        apk[0x3000 + libc.segments[0].offset as usize + 100] ^= 1;
        fs::write(&file, &apk).unwrap();
        assert_eq!(compare(&libc, &maps), Some(false));

        fs::remove_file(&file).unwrap();
        assert_eq!(compare(&libc, &maps), None);
    }
}
