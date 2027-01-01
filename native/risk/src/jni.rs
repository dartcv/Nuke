//! libnuke_risk.so, with its own allocator and panic handler, as native/guard has.

use crate::{encode, scan};
use core::ptr::null_mut;
use jni_sys::{JNIEnv, jobject, jstring};

/// me.dartcv.nuke.assembly.DeviceCheck.scan: the report as text, see `encode`.
///
/// # Safety
/// Only ART calls it.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_me_dartcv_nuke_assembly_DeviceCheck_scan(env: *mut JNIEnv, _: jobject) -> jstring {
    // The notes are ASCII but for what a kernel or a vendor put into them, and JNI wants its own kind of UTF-8.
    let text: alloc::string::String = encode(&scan()).chars().map(|it| if it.is_ascii() { it } else { '?' }).collect();
    let text = alloc::ffi::CString::new(text).unwrap_or_default();
    // SAFETY: env is valid during the call, and ART copies the text.
    unsafe { ((**env).v1_6.NewStringUTF)(env, text.as_ptr()) }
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
