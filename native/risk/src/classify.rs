//! What each reading means: text in, a finding out. Nothing here touches the system.

use crate::flags::*;
use crate::{Check, ImageResult, Level};
use alloc::format;
use alloc::string::String;
use alloc::vec::Vec;

/// Collects what one check found; the worst level counts.
struct Findings {
    level: Level,
    notes: Vec<&'static str>,
    flags: u64,
}

impl Findings {
    fn new() -> Self {
        Findings { level: Level::Ok, notes: Vec::new(), flags: 0 }
    }

    fn add(&mut self, level: Level, note: &'static str, flags: u64) {
        self.level = self.level.max(level);
        self.notes.push(note);
        self.flags |= flags;
    }

    fn check(self, id: &'static str, clean: &'static str) -> Check {
        if self.notes.is_empty() { Check::new(id, Level::Ok, clean) } else { Check::new(id, self.level, self.notes.join(", ")).flagged(self.flags) }
    }
}

fn mentions(text: &str, names: &[&str]) -> bool {
    let text = text.to_ascii_lowercase();
    names.iter().any(|name| text.contains(name))
}

/// TracerPid of /proc/self/status.
pub fn debugger(status: Option<&str>) -> Check {
    let Some(status) = status else { return Check::new("debugger", Level::Unknown, "process status not readable") };
    let tracer = status.lines().find_map(|line| line.strip_prefix("TracerPid:")?.trim().parse::<u64>().ok());
    match tracer {
        Some(0) => Check::new("debugger", Level::Ok, "no tracer attached"),
        Some(pid) => Check::new("debugger", Level::Alert, format!("traced by process {pid}")).flagged(DEBUGGER | GDB_PTRACE),
        None => Check::new("debugger", Level::Unknown, "no tracer field in the status"),
    }
}

/// Libraries that the environment makes the linker load.
pub fn injection(preload: Option<&str>, audit: Option<&str>) -> Check {
    let set = |value: Option<&str>| value.is_some_and(|text| !text.trim().is_empty());
    let found = match (set(preload), set(audit)) {
        (false, false) => return Check::new("injection", Level::Ok, "no LD_PRELOAD or LD_AUDIT"),
        (true, false) => "LD_PRELOAD is set",
        (false, true) => "LD_AUDIT is set",
        (true, true) => "LD_PRELOAD and LD_AUDIT are set",
    };
    Check::new("injection", Level::Alert, found).flagged(LINKER_ENV)
}

const FRIDA_NAMES: [&str; 3] = ["frida", "gum-js", "linjector"];

pub fn frida(maps: Option<&str>, threads: &[String], descriptors: &[String]) -> Check {
    if maps.is_none() && threads.is_empty() && descriptors.is_empty() {
        return Check::new("frida", Level::Unknown, "memory map and threads not readable");
    }
    let mut found = Findings::new();
    if maps.is_some_and(|text| mentions(text, &FRIDA_NAMES)) {
        found.add(Level::Alert, "Frida seen in the memory map", FRIDA | PROC_MAPS | HOOK_SURFACE);
    }
    if threads.iter().any(|name| mentions(name, &["gum-js-loop", "frida"])) {
        found.add(Level::Alert, "Frida seen in the thread names", FRIDA);
    }
    if descriptors.iter().any(|target| mentions(target, &["frida"])) {
        found.add(Level::Alert, "Frida seen in the file descriptors", FRIDA);
    }
    found.check("frida", "no Frida trace found")
}

/// Open files that only a debugger or something that copies memory would have.
pub fn descriptors(targets: &[String]) -> Check {
    if targets.is_empty() {
        return Check::new("descriptors", Level::Unknown, "file descriptors not readable");
    }
    let mut found = Findings::new();
    if targets.iter().any(|target| mentions(target, &["gdbserver", "lldb-server"])) {
        found.add(Level::Alert, "holds a debug server", FD_SUSPICIOUS | GDB_PTRACE | HOOK_SURFACE);
    }
    if targets.iter().any(|target| target == "/proc/self/mem" || mentions(target, &["memdump"])) {
        found.add(Level::Alert, "holds a memory dump", FD_SUSPICIOUS | DUMP_SURFACE);
    }
    found.check("descriptors", "no debugger or dump descriptor")
}

/// What the check of the module's own signature stands on: the library that does it (docs/04 section 9), and libc, through
/// which it reads the APK. Only a release that a framework loads has the library.
pub fn signature_path(module: ImageResult, libc: ImageResult) -> Check {
    let mut found = Findings::new();
    if module == ImageResult::Mismatch {
        found.add(Level::Alert, "code of the module library differs from its file", EXEC_INTEGRITY | SIGNATURE_HOOK | PROC_MAPS);
    }
    if libc == ImageResult::Mismatch {
        found.add(Level::Alert, "code of libc differs from its file", EXEC_INTEGRITY | SIGNATURE_HOOK | HOOK_SURFACE);
    }
    if found.notes.is_empty() && (module, libc) != (ImageResult::Match, ImageResult::Match) {
        let state = |result| match result {
            ImageResult::Match => "matches",
            ImageResult::Mismatch => "differs",
            ImageResult::Unavailable => "not readable",
            ImageResult::NotLoaded => "not loaded",
        };
        return Check::new("signature_path", Level::Unknown, format!("module library {}, libc {}", state(module), state(libc)));
    }
    found.check("signature_path", "code of the module library and libc matches the files")
}

const XPOSED_NAMES: &[&str] = &["xposed", "lsposed", "edxp", "lspatch", "taichi", "liblspd"];
const ZYGISK_NAMES: &[&str] = &["riru", "zygisk"];
const MAGISK_NAMES: &[&str] = &["magisk", "shamiko"];
const ROOT_TOOL_NAMES: &[&str] = &["kernelsu", "apatch", "adbroot"];
const OTHER_HOOK_NAMES: &[&str] = &["substrate", "cydia", "libwhale", "sandhook", "libepic"];
const BRIDGE_NAMES: &[&str] = &["libhoudini", "ndk_translation"];

/// Tools whose name stands in the memory map. The module's own libraries do not count.
pub fn maps_tools(maps: Option<&str>) -> Check {
    let Some(maps) = maps else { return Check::new("maps_tools", Level::Unknown, "memory map not readable") };
    let seen = |names| maps.lines().any(|line| mentions(line, names) && !line.contains("libnuke_"));
    let mut found = Findings::new();
    let tools = [
        (XPOSED_NAMES, Level::Info, "Xposed family", XPOSED | HOOK_SURFACE),
        (ZYGISK_NAMES, Level::Info, "Riru or Zygisk", ZYGISK | HOOK_SURFACE),
        (MAGISK_NAMES, Level::Info, "Magisk", MAGISK),
        (ROOT_TOOL_NAMES, Level::Info, "KernelSU or APatch", ROOT_TOOL | KERNEL_TAMPER),
        (OTHER_HOOK_NAMES, Level::Warn, "another hooking library", OTHER_HOOK | HOOK_SURFACE),
        (BRIDGE_NAMES, Level::Info, "an ARM translation layer", NATIVE_BRIDGE),
    ];
    for (names, level, note, flags) in tools {
        if seen(names) {
            found.add(level, note, flags | PROC_MAPS);
        }
    }
    found.check("maps_tools", "no hook or root tool named in the memory map")
}

/// The library that checks the signature.
pub const MODULE_LIBRARY: &str = "libnuke_guard.so";

/// Memory that is both writable and executable, code without a file, and the module's library from an odd place.
pub fn maps_memory(maps: Option<&str>) -> Check {
    let Some(maps) = maps else { return Check::new("maps_memory", Level::Unknown, "memory map not readable") };
    let (mut writable, mut without_file, mut odd) = (false, false, false);
    let mut libraries: Vec<&str> = Vec::new();
    for line in maps.lines() {
        let mut fields = line.split_ascii_whitespace().skip(1);
        let (permissions, path) = (fields.next().unwrap_or(""), fields.nth(3).unwrap_or(""));
        let gone = mentions(line, &["memfd:"]) || line.contains("(deleted)");
        if path.rsplit('/').next() == Some(MODULE_LIBRARY) {
            if !libraries.contains(&path) {
                libraries.push(path);
            }
            odd |= gone || mentions(path, &["/data/local/tmp", "/sdcard"]);
        }
        // The JIT leaves such memory on every device.
        if permissions.contains('x') && !mentions(line, &["jit-", "jit_", "doublemapper"]) {
            writable |= permissions.contains('w');
            without_file |= gone;
        }
    }
    let mut found = Findings::new();
    if writable {
        found.add(Level::Info, "writable and executable mapping", WX_MAPPING | HOOK_SURFACE);
    }
    if without_file {
        found.add(Level::Info, "executable memory from a deleted or memory file", MEMFD_DELETED | HOOK_SURFACE);
    }
    if odd {
        found.add(Level::Warn, "module library from a temporary or deleted file", NATIVE_PATH);
    }
    if libraries.len() > 1 {
        found.add(Level::Warn, "module library mapped from more than one path", MULTI_MAPPING);
    }
    found.check("maps_memory", "no unusual executable mapping")
}

/// Whether something listens on 27042 or 27043, as /proc/net/tcp shows it.
fn listens_for_frida(tcp: &str) -> bool {
    tcp.lines().any(|line| {
        let mut fields = line.split_ascii_whitespace().skip(1);
        let (local, state) = (fields.next().unwrap_or(""), fields.nth(1).unwrap_or(""));
        let port = local.rsplit(':').next().unwrap_or("");
        state == "0A" && ["69A2", "69A3"].iter().any(|it| port.eq_ignore_ascii_case(it))
    })
}

const PROXY_VARIABLES: [&str; 5] = ["http_proxy=", "https_proxy=", "all_proxy=", "proxy_host=", "socks_proxy_host="];

/// Newer Android versions hide most of /proc/net, so often only the proxy is left.
pub fn network(tcp: Option<&str>, unix: Option<&str>, environ: Option<&str>) -> Check {
    if tcp.is_none() && unix.is_none() && environ.is_none() {
        return Check::new("network", Level::Unknown, "network state not readable");
    }
    let mut found = Findings::new();
    if tcp.is_some_and(listens_for_frida) {
        found.add(Level::Warn, "Frida's default port is listening", NETWORK_SURFACE);
    }
    if unix.is_some_and(|text| mentions(text, &FRIDA_NAMES)) {
        found.add(Level::Warn, "a socket named after Frida", NETWORK_SURFACE | HOOK_SURFACE);
    }
    let is_proxy = |entry: &str| PROXY_VARIABLES.iter().any(|name| entry.to_ascii_lowercase().starts_with(name));
    if environ.is_some_and(|text| text.split('\0').any(is_proxy)) {
        found.add(Level::Info, "a proxy is set in the environment", PROXY);
    }
    found.check("network", "no Frida port, socket or proxy")
}

/// Finding none says little: root managers hide su from apps.
pub fn root(found: &[&str]) -> Check {
    if found.is_empty() {
        return Check::new("root", Level::Ok, "no su binary in the usual places");
    }
    Check::new("root", Level::Info, format!("su found: {}", found.join(", "))).flagged(SU_BINARY)
}

/// What the bootloader told Android. An open one is only a state; a failed boot check is not.
pub fn bootloader(device: Option<&str>, locked: Option<&str>, verified: Option<&str>, verity: Option<&str>) -> Check {
    if device.is_none() && locked.is_none() && verified.is_none() && verity.is_none() {
        return Check::new("bootloader", Level::Unknown, "boot state properties not readable");
    }
    let is = |value: Option<&str>, state: &str| value.is_some_and(|it| it.trim().eq_ignore_ascii_case(state));
    let mut found = Findings::new();
    if is(verified, "red") {
        found.add(Level::Warn, "verified boot failed (red)", BOOT_UNLOCKED);
    }
    if is(verity, "disabled") || is(verity, "eio") {
        found.add(Level::Warn, "dm-verity is not enforcing", KERNEL_TAMPER);
    }
    if is(device, "unlocked") || is(locked, "0") || is(verified, "orange") {
        found.add(Level::Info, "bootloader is unlocked", BOOT_UNLOCKED);
    }
    if is(verified, "yellow") {
        found.add(Level::Info, "verified boot with a custom key (yellow)", 0);
    }
    found.check("bootloader", "bootloader locked, verified boot intact")
}

pub fn selinux(enforce: Option<&str>) -> Check {
    match enforce.map(str::trim) {
        Some("1") => Check::new("selinux", Level::Ok, "enforcing"),
        Some("0") => Check::new("selinux", Level::Warn, "permissive").flagged(SELINUX_PERMISSIVE | KERNEL_TAMPER),
        Some(_) => Check::new("selinux", Level::Unknown, "unexpected enforce value"),
        None => Check::new("selinux", Level::Unknown, "mode not readable"),
    }
}

/// /sys/fs/selinux/status holds five numbers: version, sequence, enforcing, loaded policies, deny unknown. A root tool that
/// changes the policy moves the counters. What is usual was learned from devices, so a difference is a hint.
pub fn selinux_policy(status: Option<&[u8]>) -> Check {
    let numbers: Vec<u32> = status.unwrap_or_default().as_chunks().0.iter().map(|it| u32::from_ne_bytes(*it)).collect();
    let [version, sequence, enforcing, loads, deny_unknown, ..] = numbers[..] else {
        return Check::new("selinux_policy", Level::Unknown, "policy status not readable");
    };
    if (version, enforcing, deny_unknown) == (1, 1, 1) && matches!((sequence, loads), (4, 1) | (0, 0)) {
        return Check::new("selinux_policy", Level::Ok, "policy status as after a normal boot");
    }
    let detail = format!("policy status differs from the usual boot (sequence {sequence}, loads {loads})");
    Check::new("selinux_policy", Level::Warn, detail).flagged(KERNEL_TAMPER)
}

/// Both are closed to apps on a normal system.
pub fn kernel_exposure(kallsyms: Option<&str>, kcore_readable: bool) -> Check {
    let symbols = kallsyms.is_some_and(|text| {
        text.lines().any(|line| {
            let mut fields = line.split_ascii_whitespace();
            let address = fields.next().unwrap_or("");
            address.chars().any(|digit| digit != '0') && matches!(fields.next(), Some("T" | "t"))
        })
    });
    let mut found = Findings::new();
    if symbols {
        found.add(Level::Warn, "kernel symbol addresses are readable", KERNEL_TAMPER);
    }
    if kcore_readable {
        found.add(Level::Warn, "/proc/kcore is readable", KERNEL_TAMPER | DUMP_SURFACE);
    }
    found.check("kernel_exposure", "kernel symbols hidden, /proc/kcore closed")
}

const SYSTEM_MOUNTS: [&str; 5] = ["/system", "/vendor", "/product", "/system_ext", "/odm"];

/// What root tools mount, and system partitions that can be changed.
pub fn mounts(mountinfo: Option<&str>) -> Check {
    let Some(text) = mountinfo else { return Check::new("mounts", Level::Unknown, "mount table not readable") };
    let mut found = Findings::new();
    if mentions(text, &["kernelsu", "/ksu", "apatch", "/data/adb", "debug_ramdisk"]) {
        found.add(Level::Info, "a root tool mounts something", ROOT_TOOL | KERNEL_TAMPER);
    }
    if mentions(text, &["magisk"]) {
        found.add(Level::Info, "Magisk mounts something", MAGISK);
    }
    if mentions(text, &["xposed", "lsposed"]) {
        found.add(Level::Info, "Xposed files are mounted", XPOSED | HOOK_SURFACE);
    }
    let (mut overlay, mut writable) = (false, false);
    for line in text.lines() {
        let (mount, source) = line.split_once(" - ").unwrap_or((line, ""));
        let mut fields = mount.split_ascii_whitespace().skip(4);
        if let (Some(place), Some(options)) = (fields.next(), fields.next())
            && SYSTEM_MOUNTS.contains(&place)
        {
            overlay |= source.split_ascii_whitespace().next() == Some("overlay");
            writable |= options.split(',').any(|it| it == "rw");
        }
    }
    if overlay {
        found.add(Level::Warn, "a system partition is an overlay", KERNEL_TAMPER | ROOT_TOOL);
    }
    if writable {
        found.add(Level::Warn, "a system partition is writable", KERNEL_TAMPER);
    }
    found.check("mounts", "no root tool mounts, system partitions read-only")
}

pub fn build(tags: Option<&str>, debuggable: Option<&str>, secure: Option<&str>) -> Check {
    if tags.is_none() && debuggable.is_none() && secure.is_none() {
        return Check::new("build", Level::Unknown, "build properties not readable");
    }
    let mut found = Findings::new();
    if debuggable.map(str::trim) == Some("1") {
        found.add(Level::Warn, "debuggable build", DEBUGGABLE_BUILD);
    }
    if secure.map(str::trim) == Some("0") {
        found.add(Level::Warn, "ro.secure is 0", DEBUGGABLE_BUILD);
    }
    // Only worth a word when nothing worse was found.
    if found.notes.is_empty() && tags.is_some_and(|text| mentions(text, &["test-keys"])) {
        found.add(Level::Info, "built with test keys", TEST_KEYS);
    }
    found.check("build", "release keys, not a debuggable build")
}

/// What an emulated Android runtime such as unidbg does not have. None could not be read, which says nothing, so only four
/// failures count.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct Probes {
    /// The code of libc is the code in its file.
    pub loader: Option<bool>,
    /// See [auxv_sane].
    pub auxv: Option<bool>,
    /// Android's system properties exist.
    pub properties: Option<bool>,
    /// See [runtime_maps_sane].
    pub maps: Option<bool>,
}

pub fn emulator(qemu: Option<&str>, hardware: Option<&str>, native_bridge: Option<&str>, probes: Probes) -> Check {
    let bridge = native_bridge.map(str::trim).is_some_and(|it| !matches!(it, "" | "0") && !it.eq_ignore_ascii_case("false"));
    if qemu.map(str::trim) == Some("1") || hardware.is_some_and(|it| mentions(it, &["goldfish", "ranchu"])) {
        Check::new("emulator", Level::Info, "running in an emulator")
    } else if bridge {
        Check::new("emulator", Level::Info, "a native bridge translates code").flagged(NATIVE_BRIDGE)
    } else if [probes.loader, probes.auxv, probes.properties, probes.maps] == [Some(false); 4] {
        Check::new("emulator", Level::Info, "runtime structure fails all four probes, as an emulated one does")
    } else if qemu.is_none() && hardware.is_none() && native_bridge.is_none() {
        Check::new("emulator", Level::Unknown, "emulator properties not readable")
    } else {
        Check::new("emulator", Level::Ok, "real device, no native bridge")
    }
}

/// Whether /proc/self/auxv is one a kernel wrote: pairs of 64-bit words up to AT_NULL, with a possible page size, the name of
/// the platform and random bytes.
pub fn auxv_sane(bytes: &[u8]) -> bool {
    const AT_NULL: u64 = 0;
    const AT_PAGESZ: u64 = 6;
    const AT_PLATFORM: u64 = 15;
    const AT_RANDOM: u64 = 25;

    let (mut page_size, mut platform, mut random) = (false, false, false);
    for entry in bytes.as_chunks::<16>().0 {
        let [kind, value] = [0, 8].map(|at| u64::from_le_bytes(entry[at..at + 8].try_into().unwrap_or_default()));
        match kind {
            AT_NULL => return page_size && platform && random,
            AT_PAGESZ => page_size = value.is_power_of_two() && (4096..=65536).contains(&value),
            AT_PLATFORM => platform = value != 0,
            AT_RANDOM => random = value != 0,
            _ => {}
        }
    }
    false
}

/// Whether the memory map holds the system's libc, and ART or the linker.
pub fn runtime_maps_sane(maps: &str) -> bool {
    maps.contains("libc.so")
        && (maps.contains("/apex/com.android.runtime/") || maps.contains("/system/"))
        && (maps.contains("libart.so") || maps.contains("linker64"))
}

pub fn adbd(service: Option<&str>) -> Check {
    match service.map(str::trim) {
        Some(state) if state.eq_ignore_ascii_case("running") => Check::new("adbd", Level::Info, "adbd is running").flagged(ADBD_RUNNING),
        Some(_) => Check::new("adbd", Level::Ok, "adbd is not running"),
        None => Check::new("adbd", Level::Unknown, "service state not readable"),
    }
}
