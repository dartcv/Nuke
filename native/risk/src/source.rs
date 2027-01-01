//! Reads the process and the device, and runs every check on what it read.

use crate::classify::*;
use crate::{Check, ImageResult, Report, check_loaded};
use alloc::ffi::CString;
use alloc::format;
use alloc::string::{String, ToString};
use alloc::vec;
use alloc::vec::Vec;
use core::ffi::{CStr, c_int};
use core::ptr::null_mut;

// Enough for every real process; it keeps a check quick in one with a huge map or thousands of descriptors.
const MAX_BYTES: usize = 4 * 1024 * 1024;
const MAX_ENTRIES: usize = 1024;
const SU_PATHS: [&str; 5] = ["/system/bin/su", "/system/xbin/su", "/system/sbin/su", "/sbin/su", "/debug_ramdisk/su"];
const LIBC: &str = if cfg!(target_os = "android") { "libc.so" } else { "libc.so.6" };

fn open(path: &str) -> Option<c_int> {
    let path = CString::new(path).ok()?;
    // SAFETY: the path is a C string.
    let file = unsafe { libc::open(path.as_ptr(), libc::O_RDONLY | libc::O_CLOEXEC) };
    (file >= 0).then_some(file)
}

/// The first `limit` bytes at most.
fn read(path: &str, limit: usize) -> Option<Vec<u8>> {
    let file = open(path)?;
    let mut bytes = Vec::new();
    let mut buffer = [0u8; 4096];
    let mut whole = true;
    while bytes.len() < limit {
        let wanted = buffer.len().min(limit - bytes.len());
        // SAFETY: the buffer holds that many bytes.
        let count = unsafe { libc::read(file, buffer.as_mut_ptr().cast(), wanted) };
        if count <= 0 {
            whole = count == 0;
            break;
        }
        bytes.extend_from_slice(&buffer[..count as usize]);
    }
    // SAFETY: the file is open and is not used again.
    unsafe { libc::close(file) };
    whole.then_some(bytes)
}

fn text(path: &str) -> Option<String> {
    read(path, MAX_BYTES).map(|bytes| String::from_utf8_lossy(&bytes).into_owned())
}

/// None when there is no such file, or an empty one.
pub(crate) fn with_file<T>(path: &str, action: impl FnOnce(&[u8]) -> T) -> Option<T> {
    let file = open(path)?;
    // SAFETY: the mapping has the file's size and lives until after the action. The file of a loaded library does not shrink.
    unsafe {
        let mut info: libc::stat = core::mem::zeroed();
        let known = libc::fstat(file, &mut info) == 0 && info.st_size > 0;
        let size = info.st_size as usize;
        let memory = if known { libc::mmap(null_mut(), size, libc::PROT_READ, libc::MAP_PRIVATE, file, 0) } else { libc::MAP_FAILED };
        libc::close(file);
        if memory == libc::MAP_FAILED {
            return None;
        }
        let result = action(core::slice::from_raw_parts(memory.cast(), size));
        libc::munmap(memory, size);
        Some(result)
    }
}

/// The paths of what is in a folder; none when it cannot be read.
fn entries(folder: &str) -> Vec<String> {
    let mut paths = Vec::new();
    let Ok(name) = CString::new(folder) else { return paths };
    // SAFETY: the folder stays open during the loop, and an entry is used before the next one is read.
    unsafe {
        let open = libc::opendir(name.as_ptr());
        if open.is_null() {
            return paths;
        }
        while paths.len() < MAX_ENTRIES {
            let entry = libc::readdir(open);
            if entry.is_null() {
                break;
            }
            let name = CStr::from_ptr((*entry).d_name.as_ptr()).to_string_lossy();
            if !name.starts_with('.') {
                paths.push(format!("{folder}/{name}"));
            }
        }
        libc::closedir(open);
    }
    paths
}

fn link_target(path: &str) -> Option<String> {
    let path = CString::new(path).ok()?;
    let mut buffer = [0u8; 512];
    // SAFETY: the buffer has the size that is given.
    let count = unsafe { libc::readlink(path.as_ptr(), buffer.as_mut_ptr().cast(), buffer.len()) };
    (count > 0).then(|| String::from_utf8_lossy(&buffer[..count as usize]).into_owned())
}

fn exists(path: &str) -> bool {
    // SAFETY: the path is a C string.
    CString::new(path).is_ok_and(|path| unsafe { libc::access(path.as_ptr(), libc::F_OK) } == 0)
}

fn variable(name: &CStr) -> Option<String> {
    // SAFETY: the value is copied at once.
    unsafe {
        let value = libc::getenv(name.as_ptr());
        (!value.is_null()).then(|| CStr::from_ptr(value).to_string_lossy().into_owned())
    }
}

#[cfg(target_os = "android")]
fn property(name: &CStr) -> Option<String> {
    let mut buffer = [0u8; libc::PROP_VALUE_MAX as usize];
    // SAFETY: bionic writes at most that many bytes, the terminator included.
    let length = unsafe { libc::__system_property_get(name.as_ptr(), buffer.as_mut_ptr().cast()) };
    (length > 0).then(|| String::from_utf8_lossy(&buffer[..length as usize]).into_owned())
}

// Only Android has them.
#[cfg(not(target_os = "android"))]
fn property(_: &CStr) -> Option<String> {
    None
}

/// Runs every check, always in the same order.
pub fn scan() -> Report {
    let maps = text("/proc/self/maps");
    let maps = maps.as_deref();
    let threads: Vec<String> =
        entries("/proc/self/task").iter().filter_map(|it| text(&format!("{it}/comm"))).map(|it| it.trim().to_string()).collect();
    let targets: Vec<String> = entries("/proc/self/fd").iter().filter_map(|it| link_target(it)).collect();
    let su: Vec<&str> = SU_PATHS.into_iter().filter(|it| exists(it)).collect();
    let tcp = match (text("/proc/net/tcp"), text("/proc/net/tcp6")) {
        (None, None) => None,
        (v4, v6) => Some(format!("{}\n{}", v4.unwrap_or_default(), v6.unwrap_or_default())),
    };
    let libc = check_loaded(LIBC, maps);
    let (debuggable, secure) = (property(c"ro.debuggable"), property(c"ro.secure"));
    let probes = Probes {
        loader: match libc {
            ImageResult::Match => Some(true),
            ImageResult::Mismatch | ImageResult::NotLoaded => Some(false),
            ImageResult::Unavailable => None,
        },
        auxv: read("/proc/self/auxv", 4096).as_deref().map(auxv_sane),
        // Anywhere else this is not known rather than failed.
        properties: cfg!(target_os = "android").then(|| debuggable.is_some() || secure.is_some()),
        maps: maps.map(runtime_maps_sane),
    };
    let checks: Vec<Check> = vec![
        debugger(text("/proc/self/status").as_deref()),
        injection(variable(c"LD_PRELOAD").as_deref(), variable(c"LD_AUDIT").as_deref()),
        frida(maps, &threads, &targets),
        descriptors(&targets),
        signature_path(check_loaded(MODULE_LIBRARY, maps), libc),
        maps_tools(maps),
        maps_memory(maps),
        network(tcp.as_deref(), text("/proc/net/unix").as_deref(), text("/proc/self/environ").as_deref()),
        root(&su),
        bootloader(
            property(c"ro.boot.vbmeta.device_state").as_deref(),
            property(c"ro.boot.flash.locked").as_deref(),
            property(c"ro.boot.verifiedbootstate").as_deref(),
            property(c"ro.boot.veritymode").as_deref(),
        ),
        selinux(text("/sys/fs/selinux/enforce").as_deref()),
        selinux_policy(read("/sys/fs/selinux/status", 20).as_deref()),
        // It is huge and closed to apps, so a few bytes tell enough.
        kernel_exposure(
            read("/proc/kallsyms", 8192).map(|it| String::from_utf8_lossy(&it).into_owned()).as_deref(),
            read("/proc/kcore", 16).is_some_and(|it| !it.is_empty()),
        ),
        mounts(text("/proc/self/mountinfo").as_deref()),
        build(property(c"ro.build.tags").as_deref(), debuggable.as_deref(), secure.as_deref()),
        emulator(
            property(c"ro.kernel.qemu").as_deref(),
            property(c"ro.hardware").as_deref(),
            property(c"ro.dalvik.vm.native.bridge").as_deref(),
            probes,
        ),
        adbd(property(c"init.svc.adbd").as_deref()),
    ];
    Report::new(checks)
}
