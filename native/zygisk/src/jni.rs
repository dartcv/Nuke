//! Loads the DEX files, registers the Hook driver's methods and calls the Kotlin entry (docs/04 section 7.2).

use crate::abi::Env;
use crate::artifacts;
use crate::payload::Payload;
use crate::record::Record;
use crate::starts::Start;
use crate::sys;
use alloc::borrow::ToOwned;
use alloc::ffi::CString;
use alloc::format;
use alloc::string::{String, ToString};
use alloc::vec::Vec;
use core::ffi::{CStr, c_char, c_int, c_void};
use core::ptr::{null, null_mut};
use jni_sys::{JNI_OK, JNINativeMethod, JavaVM, jboolean, jclass, jobject, jsize, jstring, jvalue};

const DRIVER: &CStr = c"me.dartcv.nuke.backend.lsplant.JniLsplantDriver";
const ENTRY: &CStr = c"me.dartcv.nuke.loader.zygisk.ZygiskEntry";
const TAG: &CStr = c"Nuke/Zygisk";
const LOG_INFO: c_int = 4;

unsafe extern "C" {
    fn __android_log_write(priority: c_int, tag: *const c_char, text: *const c_char) -> c_int;

    // shim/lsplant_shim.cpp
    fn nuke_lsplant_init(env: Env, reason: *mut c_char, size: usize) -> bool;
    fn nuke_lsplant_hook(env: Env, class: jclass, target: jobject, bridge: jobject, callback: jobject) -> jobject;
    fn nuke_lsplant_deoptimize(env: Env, class: jclass, target: jobject) -> jboolean;
}

/// Calls a function of the JNI table, which is that of JNI 1.6 in ART.
macro_rules! call {
    ($env:expr, $name:ident $(, $argument:expr)*) => {{
        let env: Env = $env;
        ((**env).v1_6.$name)(env $(, $argument)*)
    }};
}

pub fn start(env: Env, payload: Payload, process: &str, data_dir: &str, record: &mut Record) {
    let mut step = |text: &str| {
        log(text);
        record.step(text);
        // The next step may end the process.
        record.write(data_dir, process);
    };
    // SAFETY: env belongs to this thread, and the frame releases every local reference made here.
    unsafe {
        if call!(env, PushLocalFrame, 64) != JNI_OK {
            call!(env, ExceptionClear);
            return step("bootstrap_failed:local frame");
        }
        if let Err(at) = run(env, payload, process, data_dir, &mut step) {
            step(&format!("bootstrap_failed:{at}"));
        }
        call!(env, PopLocalFrame, null_mut());
    }
}

unsafe fn run(env: Env, payload: Payload, process: &str, data_dir: &str, step: &mut dyn FnMut(&str)) -> Result<(), String> {
    let Payload { dex, files } = payload;
    // SAFETY: as for the caller; every result is checked before it is used.
    unsafe {
        let class_loader = checked(env, call!(env, FindClass, c"java/lang/ClassLoader".as_ptr()), "ClassLoader")?;
        let load_class = method(env, class_loader, c"loadClass", c"(Ljava/lang/String;)Ljava/lang/Class;")?;
        // First, since the class loader finds the native libraries inside of the APK there.
        let artifacts = artifacts::install(data_dir, &files).map_err(|error| format!("artifacts: {error}"))?;
        step("artifacts_written");
        let loader = memory_loader(env, class_loader, dex, &artifacts)?;
        // Kept to the end of the process, as this library is.
        checked(env, call!(env, NewGlobalRef, loader), "NewGlobalRef")?;
        step("classloader_ok");

        let load = |name: &CStr| {
            let name = checked(env, call!(env, NewStringUTF, name.as_ptr()), "NewStringUTF")?;
            checked(env, call!(env, CallObjectMethodA, loader, load_class, [jvalue { l: name }].as_ptr()), "loadClass")
        };
        let methods = [
            native(c"nativeInitialize", c"()Ljava/lang/String;", native_initialize as *mut c_void),
            native(
                c"nativeHook",
                c"(Ljava/lang/reflect/Executable;Ljava/lang/Object;Ljava/lang/reflect/Method;)Ljava/lang/reflect/Method;",
                nuke_lsplant_hook as *mut c_void,
            ),
            native(c"nativeDeoptimize", c"(Ljava/lang/reflect/Executable;)Z", nuke_lsplant_deoptimize as *mut c_void),
        ];
        let driver = load(DRIVER)?;
        if call!(env, RegisterNatives, driver, methods.as_ptr(), methods.len() as jsize) != JNI_OK {
            call!(env, ExceptionClear);
            return Err("RegisterNatives".to_owned());
        }
        step("natives_registered");

        let Some(start) = Start::begin(&artifacts, process) else {
            step("skipped:crashed starts");
            return Ok(());
        };

        let entry = load(ENTRY)?;
        let signature = c"(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;";
        let bootstrap = call!(env, GetStaticMethodID, entry, c"bootstrap".as_ptr(), signature.as_ptr());
        checked(env, bootstrap as jobject, "ZygiskEntry.bootstrap")?;
        let arguments = [new_string(env, process)?, new_string(env, &artifacts)?].map(|l| jvalue { l });
        let reason = call!(env, CallStaticObjectMethodA, entry, bootstrap, arguments.as_ptr());
        if call!(env, ExceptionCheck) {
            call!(env, ExceptionClear);
            start.finish();
            return Err("exception".to_owned());
        }
        match string(env, reason) {
            Some(reason) => {
                start.finish();
                Err(reason)
            }
            None => {
                step("bootstrap_returned");
                Ok(())
            }
        }
    }
}

/// `new InMemoryDexClassLoader(ByteBuffer[], <libraries of the APK>, ClassLoader.getSystemClassLoader())`. Before Android 10
/// there is only the constructor without the second argument, so System.loadLibrary finds nothing there.
unsafe fn memory_loader(env: Env, class_loader: jclass, dex: Vec<Vec<u8>>, artifacts: &str) -> Result<jobject, String> {
    // SAFETY: as for the caller. The buffers' memory is never freed.
    unsafe {
        let get_system = call!(
            env, GetStaticMethodID, class_loader, c"getSystemClassLoader".as_ptr(), c"()Ljava/lang/ClassLoader;".as_ptr()
        );
        checked(env, get_system as jobject, "getSystemClassLoader")?;
        let parent = call!(env, CallStaticObjectMethodA, class_loader, get_system, null());
        checked(env, parent, "system class loader")?;
        let byte_buffer = checked(env, call!(env, FindClass, c"java/nio/ByteBuffer".as_ptr()), "ByteBuffer")?;
        let buffers = checked(env, call!(env, NewObjectArray, dex.len() as jsize, byte_buffer, null_mut()), "ByteBuffer[]")?;
        for (index, bytes) in dex.into_iter().enumerate() {
            let bytes = bytes.leak();
            let buffer = call!(env, NewDirectByteBuffer, bytes.as_mut_ptr().cast(), bytes.len() as i64);
            checked(env, buffer, "NewDirectByteBuffer")?;
            call!(env, SetObjectArrayElement, buffers, index as jsize, buffer);
            call!(env, DeleteLocalRef, buffer);
        }
        let memory_loader = call!(env, FindClass, c"dalvik/system/InMemoryDexClassLoader".as_ptr());
        checked(env, memory_loader, "InMemoryDexClassLoader")?;
        let signature = c"([Ljava/nio/ByteBuffer;Ljava/lang/String;Ljava/lang/ClassLoader;)V";
        let object = if let Ok(constructor) = method(env, memory_loader, c"<init>", signature) {
            let libraries = new_string(env, &format!("{artifacts}/module.apk!/lib/arm64-v8a"))?;
            let arguments = [jvalue { l: buffers }, jvalue { l: libraries }, jvalue { l: parent }];
            call!(env, NewObjectA, memory_loader, constructor, arguments.as_ptr())
        } else {
            let constructor = method(env, memory_loader, c"<init>", c"([Ljava/nio/ByteBuffer;Ljava/lang/ClassLoader;)V")?;
            let arguments = [jvalue { l: buffers }, jvalue { l: parent }];
            call!(env, NewObjectA, memory_loader, constructor, arguments.as_ptr())
        };
        checked(env, object, "loading the DEX files")
    }
}

/// What the initializing thread gets and returns.
struct Initialization {
    vm: *mut JavaVM,
    ready: bool,
    reason: [u8; 1024],
}

/// LSPlant looks up private members of ART. On a thread of its own, no caller from the payload is on the stack, whose
/// access to them would be refused.
unsafe extern "system" fn native_initialize(env: Env, _: jclass) -> jstring {
    let mut state = Initialization { vm: null_mut(), ready: false, reason: [0; 1024] };
    // SAFETY: ART calls it with the thread's environment, and the state outlives the new thread.
    unsafe {
        if call!(env, GetJavaVM, &mut state.vm) != JNI_OK || !sys::on_new_thread(initialize, (&raw mut state).cast()) {
            return call!(env, NewStringUTF, c"the thread cannot be started".as_ptr());
        }
        if state.ready {
            return null_mut();
        }
        let reason = CStr::from_bytes_until_nul(&state.reason).unwrap_or(c"unknown");
        call!(env, NewStringUTF, reason.as_ptr())
    }
}

extern "C" fn initialize(state: *mut c_void) -> *mut c_void {
    // SAFETY: native_initialize passes its state and waits; the environment is this thread's own.
    unsafe {
        let state = &mut *state.cast::<Initialization>();
        let vm = state.vm;
        let mut env = null_mut();
        if ((**vm).v1_4.AttachCurrentThread)(vm, &mut env, null_mut()) == JNI_OK {
            state.ready = nuke_lsplant_init(env.cast(), state.reason.as_mut_ptr().cast(), state.reason.len());
            ((**vm).v1_4.DetachCurrentThread)(vm);
        }
    }
    null_mut()
}

fn native(name: &CStr, signature: &CStr, function: *mut c_void) -> JNINativeMethod {
    JNINativeMethod { name: name.as_ptr().cast_mut(), signature: signature.as_ptr().cast_mut(), fnPtr: function }
}

/// None for null as well as for a string that cannot be read.
///
/// # Safety
/// `env` belongs to this thread, and `value` is null or one of its references to a String.
pub unsafe fn string(env: Env, value: jstring) -> Option<String> {
    if value.is_null() {
        return None;
    }
    // SAFETY: the characters are copied before they are released.
    unsafe {
        let chars = call!(env, GetStringUTFChars, value, null_mut());
        if chars.is_null() {
            call!(env, ExceptionClear);
            return None;
        }
        let text = CStr::from_ptr(chars).to_string_lossy().into_owned();
        call!(env, ReleaseStringUTFChars, value, chars);
        Some(text)
    }
}

unsafe fn new_string(env: Env, text: &str) -> Result<jstring, String> {
    let text = CString::new(text).map_err(|error| error.to_string())?;
    // SAFETY: as for the caller.
    unsafe { checked(env, call!(env, NewStringUTF, text.as_ptr()), "NewStringUTF") }
}

unsafe fn method(env: Env, class: jclass, name: &CStr, signature: &CStr) -> Result<jni_sys::jmethodID, String> {
    // SAFETY: as for the caller.
    unsafe {
        let id = call!(env, GetMethodID, class, name.as_ptr(), signature.as_ptr());
        checked(env, id as jobject, &name.to_string_lossy())?;
        Ok(id)
    }
}

/// Clears a pending exception; null and an exception are both an error at `what`.
unsafe fn checked(env: Env, value: jobject, what: &str) -> Result<jobject, String> {
    // SAFETY: as for the caller.
    unsafe {
        if call!(env, ExceptionCheck) {
            call!(env, ExceptionClear);
            return Err(what.to_owned());
        }
    }
    if value.is_null() { Err(what.to_owned()) } else { Ok(value) }
}

fn log(text: &str) {
    if let Ok(text) = CString::new(text) {
        // SAFETY: both strings end with NUL.
        unsafe { __android_log_write(LOG_INFO, TAG.as_ptr(), text.as_ptr()) };
    }
}
