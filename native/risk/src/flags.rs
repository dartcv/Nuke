//! What the checks raise, and the tripwire that decides what counts. A hard flag trips on its own. Weak flags and changes of
//! the kernel count only next to a hard one: a rooted phone or the memory of the JIT does not trip the wire, the same next to
//! a debugger does.

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Class {
    /// A debugger, an injection or an instrumentation tool in this process, or changed code.
    Hard,
    /// What such tools leave, but ordinary software too.
    Weak,
    /// The state of the device: root, an open bootloader, a changed SELinux policy.
    Env,
    /// Worth showing and nothing more.
    Note,
}

impl Class {
    pub fn code(self) -> &'static str {
        match self {
            Class::Hard => "hard",
            Class::Weak => "weak",
            Class::Env => "env",
            Class::Note => "note",
        }
    }
}

pub struct FlagInfo {
    pub name: &'static str,
    pub bit: u64,
    pub class: Class,
}

macro_rules! flags {
    ($($name:ident = $bit:expr, $class:ident;)*) => {
        $(pub const $name: u64 = 1 << $bit;)*
        /// Every flag, in the order of the bits.
        pub const CATALOGUE: &[FlagInfo] = &[$(FlagInfo { name: stringify!($name), bit: $name, class: Class::$class }),*];
    };
}

flags! {
    DEBUGGER = 0, Hard;
    GDB_PTRACE = 1, Hard;
    FRIDA = 2, Hard;
    LINKER_ENV = 3, Hard;
    FD_SUSPICIOUS = 4, Hard;
    EXEC_INTEGRITY = 5, Hard;
    SIGNATURE_HOOK = 6, Weak;
    PROC_MAPS = 7, Weak;
    HOOK_SURFACE = 8, Weak;
    MEMFD_DELETED = 9, Weak;
    WX_MAPPING = 10, Weak;
    NATIVE_PATH = 11, Weak;
    MULTI_MAPPING = 12, Weak;
    DUMP_SURFACE = 13, Weak;
    OTHER_HOOK = 14, Weak;
    NETWORK_SURFACE = 15, Weak;
    XPOSED = 16, Env;
    ZYGISK = 17, Env;
    MAGISK = 18, Env;
    ROOT_TOOL = 19, Env;
    SU_BINARY = 20, Env;
    BOOT_UNLOCKED = 21, Env;
    SELINUX_PERMISSIVE = 22, Env;
    KERNEL_TAMPER = 23, Env;
    DEBUGGABLE_BUILD = 24, Env;
    NATIVE_BRIDGE = 25, Note;
    ADBD_RUNNING = 26, Note;
    TEST_KEYS = 27, Note;
    PROXY = 28, Note;
}

fn mask(class: Class) -> u64 {
    CATALOGUE.iter().filter(|flag| flag.class == class).fold(0, |all, flag| all | flag.bit)
}

/// Those of `flags` that trip the wire; none without a hard one.
pub fn tripwire(flags: u64) -> u64 {
    let hard = mask(Class::Hard);
    if flags & hard == 0 { 0 } else { flags & (hard | mask(Class::Weak) | KERNEL_TAMPER) }
}

pub fn named(flags: u64) -> impl Iterator<Item = &'static FlagInfo> {
    CATALOGUE.iter().filter(move |flag| flags & flag.bit != 0)
}
