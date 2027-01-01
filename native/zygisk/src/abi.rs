//! The part of Zygisk's API version 4 that is used here, after zygisk.hpp (Copyright 2022-2023 John "topjohnwu" Wu, ISC).

use jni_sys::{JNIEnv, jint, jstring};
use core::ffi::{c_int, c_long, c_void};

pub const API_VERSION: c_long = 4;
pub const DLCLOSE_MODULE_LIBRARY: c_int = 1;

#[repr(C)]
pub struct ApiTable {
    pub this: *mut c_void,
    pub register_module: Option<unsafe extern "C" fn(*mut ApiTable, *mut ModuleAbi) -> bool>,
    hook_jni_native_methods: *const c_void,
    plt_hook_register: *const c_void,
    exempt_fd: *const c_void,
    plt_hook_commit: *const c_void,
    connect_companion: *const c_void,
    pub set_option: Option<unsafe extern "C" fn(*mut c_void, c_int)>,
    pub get_module_dir: Option<unsafe extern "C" fn(*mut c_void) -> c_int>,
    get_flags: *const c_void,
}

#[repr(C)]
pub struct ModuleAbi {
    pub api_version: c_long,
    pub this: *mut c_void,
    pub pre_app_specialize: unsafe extern "C" fn(*mut c_void, *mut AppSpecializeArgs),
    pub post_app_specialize: unsafe extern "C" fn(*mut c_void, *const AppSpecializeArgs),
    pub pre_server_specialize: unsafe extern "C" fn(*mut c_void, *mut c_void),
    pub post_server_specialize: unsafe extern "C" fn(*mut c_void, *const c_void),
}

/// C++ has references here, which are pointers in its ABI. Fields after the last one used are left out.
#[repr(C)]
pub struct AppSpecializeArgs {
    pub uid: *mut jint,
    gid: *mut jint,
    gids: *mut c_void,
    runtime_flags: *mut jint,
    rlimits: *mut c_void,
    mount_external: *mut jint,
    se_info: *mut jstring,
    pub nice_name: *mut jstring,
    instruction_set: *mut jstring,
    pub app_data_dir: *mut jstring,
}

pub type Env = *mut JNIEnv;
