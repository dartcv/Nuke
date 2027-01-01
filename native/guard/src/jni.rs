//! libnuke_guard.so, for the loaders that do not come through Zygisk. It has its own allocator and panic handler, as
//! native/zygisk has: Rust's std would be many times its size.

use crate::{CERTIFICATE, check};
use core::ffi::{CStr, c_int};
use core::ptr::{null, null_mut};
use jni_sys::{JNIEnv, jobject, jstring};

/// me.dartcv.nuke.loader.SignatureGuard.verify: null when the APK at the path is ours, else what is wrong.
///
/// # Safety
/// Only ART calls it.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_me_dartcv_nuke_loader_SignatureGuard_verify(env: *mut JNIEnv, _: jobject, path: jstring) -> jstring {
    // SAFETY: env and path are valid during the call, and the characters are released after their last use.
    unsafe {
        let table = &(**env).v1_6;
        let characters = if path.is_null() { null() } else { (table.GetStringUTFChars)(env, path, null_mut()) };
        if characters.is_null() {
            return (table.NewStringUTF)(env, c"no path".as_ptr());
        }
        let result = with_file(CStr::from_ptr(characters), |apk| check(apk, &CERTIFICATE)).unwrap_or(Err("the APK cannot be read"));
        (table.ReleaseStringUTFChars)(env, path, characters);
        match result {
            Ok(()) => null_mut(),
            Err(problem) => {
                let text = alloc::ffi::CString::new(problem).unwrap_or_default();
                (table.NewStringUTF)(env, text.as_ptr())
            }
        }
    }
}

/// None when there is no such file, or an empty one.
fn with_file<T>(path: &CStr, action: impl FnOnce(&[u8]) -> T) -> Option<T> {
    // SAFETY: the mapping has the file's size and lives until after the action. An installed APK does not change.
    unsafe {
        let file: c_int = libc::open(path.as_ptr(), libc::O_RDONLY | libc::O_CLOEXEC);
        if file < 0 {
            return None;
        }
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

struct Malloc;

// SAFETY: posix_memalign and free are an allocator; a failure is null, as the trait wants it.
unsafe impl core::alloc::GlobalAlloc for Malloc {
    unsafe fn alloc(&self, layout: core::alloc::Layout) -> *mut u8 {
        let mut memory = null_mut();
        // SAFETY: the alignment is a power of two, and at least the size of a pointer here.
        let failed = unsafe { libc::posix_memalign(&mut memory, layout.align().max(size_of::<usize>()), layout.size()) } != 0;
        if failed { null_mut() } else { memory.cast() }
    }

    unsafe fn dealloc(&self, memory: *mut u8, _: core::alloc::Layout) {
        // SAFETY: it came from alloc.
        unsafe { libc::free(memory.cast()) }
    }
}

#[global_allocator]
static ALLOCATOR: Malloc = Malloc;

#[panic_handler]
fn panic(_: &core::panic::PanicInfo) -> ! {
    // SAFETY: it has no conditions.
    unsafe { libc::abort() }
}
