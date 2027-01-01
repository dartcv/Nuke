//! The module's life in a process that the zygote has just forked.

use crate::abi::{API_VERSION, ApiTable, AppSpecializeArgs, DLCLOSE_MODULE_LIBRARY, Env, ModuleAbi};
use crate::payload::{self, Payload};
use crate::record::Record;
use crate::{jni, scope};
use crate::sys::Fd;
use alloc::borrow::ToOwned;
use alloc::boxed::Box;
use alloc::format;
use alloc::string::String;
use core::cell::UnsafeCell;
use core::ffi::c_void;
use core::ptr::null_mut;

/// What preAppSpecialize leaves for postAppSpecialize.
struct Selected {
    process: String,
    data_dir: String,
    payload: Option<Payload>,
    record: Record,
}

struct Module {
    api: *mut ApiTable,
    env: Env,
    selected: Option<Selected>,
}

struct Global(UnsafeCell<Module>);

// SAFETY: Zygisk makes all its calls on the one thread that was forked, one after the other.
unsafe impl Sync for Global {}

static MODULE: Global = Global(UnsafeCell::new(Module { api: null_mut(), env: null_mut(), selected: None }));

/// # Safety
/// Only for the functions that Zygisk calls, once in each.
unsafe fn module() -> &'static mut Module {
    // SAFETY: none of them runs while another does.
    unsafe { &mut *MODULE.0.get() }
}

/// # Safety
/// Only Zygisk calls it, with its table and the thread's JNI environment.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn zygisk_module_entry(api: *mut ApiTable, env: Env) {
    // The table keeps the pointer.
    let abi = Box::into_raw(Box::new(ModuleAbi {
        api_version: API_VERSION,
        // The callbacks do not read it, but Zygisk drops a module where it is null.
        this: MODULE.0.get().cast(),
        pre_app_specialize,
        post_app_specialize,
        pre_server_specialize,
        post_server_specialize,
    }));
    // SAFETY: the table is valid as long as Zygisk is loaded.
    unsafe {
        if (*api).register_module.is_some_and(|register| register(api, abi)) {
            module().api = api;
            module().env = env;
        }
    }
}

unsafe extern "C" fn pre_app_specialize(_: *mut c_void, args: *mut AppSpecializeArgs) {
    // SAFETY: Zygisk passes valid arguments.
    let module = unsafe { module() };
    module.selected = unsafe { select(module, &*args) };
    if module.selected.is_none() {
        unload(module);
    }
}

/// None when the process is none of the host's.
unsafe fn select(module: &Module, args: &AppSpecializeArgs) -> Option<Selected> {
    // SAFETY: as for the caller.
    let (uid, process, data_dir) = unsafe {
        (*args.uid, jni::string(module.env, *args.nice_name)?, jni::string(module.env, *args.app_data_dir)?)
    };
    if !scope::accepts(&process, &data_dir, uid) {
        return None;
    }
    let mut record = Record::default();
    let payload = match module_dir(module).ok_or_else(|| "no module folder".to_owned()).and_then(|dir| load(&dir)) {
        Ok(payload) => {
            record.step("pre_ok");
            Some(payload)
        }
        Err(error) => {
            record.step(&format!("pre_fail:{error}"));
            None
        }
    };
    Some(Selected { process, data_dir, payload, record })
}

fn load(dir: &Fd) -> Result<Payload, String> {
    let payload = payload::read(dir)?;
    #[cfg(feature = "verify")]
    payload::verify(&payload, &nuke_guard::CERTIFICATE)?;
    Ok(payload)
}

/// Closed again before the process is specialized; the zygote does not allow unknown open files.
fn module_dir(module: &Module) -> Option<Fd> {
    // SAFETY: the table is valid until postAppSpecialize ends, and the descriptor is ours.
    unsafe {
        let fd = ((*module.api).get_module_dir?)((*module.api).this);
        (fd >= 0).then(|| Fd(fd))
    }
}

fn unload(module: &Module) {
    // SAFETY: as above. Nothing points into the library yet.
    unsafe {
        if let Some(set_option) = (*module.api).set_option {
            set_option((*module.api).this, DLCLOSE_MODULE_LIBRARY);
        }
    }
}

unsafe extern "C" fn post_app_specialize(_: *mut c_void, _: *const AppSpecializeArgs) {
    // SAFETY: Zygisk calls it.
    let module = unsafe { module() };
    let Some(Selected { process, data_dir, payload, mut record }) = module.selected.take() else { return };
    if let Some(payload) = payload {
        jni::start(module.env, payload, &process, &data_dir, &mut record);
    }
    record.write(&data_dir, &process);
}

unsafe extern "C" fn pre_server_specialize(_: *mut c_void, _: *mut c_void) {
    // SAFETY: Zygisk calls it.
    unload(unsafe { module() });
}

unsafe extern "C" fn post_server_specialize(_: *mut c_void, _: *const c_void) {}

#[cfg(test)]
mod tests {
    use super::*;
    use core::sync::atomic::{AtomicPtr, Ordering};

    static REGISTERED: AtomicPtr<ModuleAbi> = AtomicPtr::new(null_mut());

    unsafe extern "C" fn register(_: *mut ApiTable, abi: *mut ModuleAbi) -> bool {
        REGISTERED.store(abi, Ordering::Relaxed);
        true
    }

    /// The rule is ZygiskModule::valid() of Magisk; the callbacks cannot be null in Rust. Zygisk says nothing when it
    /// drops a module.
    #[test]
    fn zygisk_accepts_the_module() {
        // SAFETY: null is a value of every field.
        let mut table: ApiTable = unsafe { core::mem::zeroed() };
        table.register_module = Some(register);
        // SAFETY: the table is valid, and the entry only keeps the environment.
        unsafe { zygisk_module_entry(&mut table, null_mut()) };
        // SAFETY: the entry has registered a module, which stays for good.
        let abi = unsafe { &*REGISTERED.load(Ordering::Relaxed) };
        assert!((1..=5).contains(&abi.api_version));
        assert!(!abi.this.is_null(), "Zygisk drops a module without an object");
    }
}
