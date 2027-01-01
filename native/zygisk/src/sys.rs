//! Files and threads straight from libc: Rust's std would more than double the size of the library.

use alloc::ffi::CString;
use alloc::format;
use alloc::string::String;
use alloc::vec::Vec;
use core::ffi::{CStr, c_int, c_void};
use core::ptr::{null, null_mut};

/// An open file, closed when dropped.
pub struct Fd(pub c_int);

impl Drop for Fd {
    fn drop(&mut self) {
        // SAFETY: nothing else owns the descriptor.
        unsafe { libc::close(self.0) };
    }
}

/// The number of an error, as errno has it.
#[derive(Debug, PartialEq)]
pub struct Errno(pub c_int);

impl core::fmt::Display for Errno {
    fn fmt(&self, f: &mut core::fmt::Formatter) -> core::fmt::Result {
        write!(f, "errno {}", self.0)
    }
}

type Result<T> = core::result::Result<T, Errno>;

fn errno() -> Errno {
    #[cfg(target_os = "android")]
    // SAFETY: it always points to the thread's errno.
    return Errno(unsafe { *libc::__errno() });
    #[cfg(not(target_os = "android"))]
    // SAFETY: as above.
    return Errno(unsafe { *libc::__errno_location() });
}

fn check(result: c_int) -> Result<c_int> {
    if result < 0 { Err(errno()) } else { Ok(result) }
}

fn c_path(path: &str) -> Result<CString> {
    CString::new(path).map_err(|_| Errno(libc::EINVAL))
}

pub fn open_at(dir: &Fd, path: &str) -> Result<Fd> {
    let path = c_path(path)?;
    let flags = libc::O_RDONLY | libc::O_CLOEXEC | libc::O_NOFOLLOW | libc::O_NONBLOCK;
    // SAFETY: the path ends with NUL.
    check(unsafe { libc::openat(dir.0, path.as_ptr(), flags) }).map(Fd)
}

/// The size of a regular file, None for anything else.
pub fn file_size(file: &Fd) -> Result<Option<u64>> {
    // SAFETY: zeroes are a valid stat, and fstat fills it.
    unsafe {
        let mut info: libc::stat = core::mem::zeroed();
        check(libc::fstat(file.0, &mut info))?;
        Ok(regular_size(&info))
    }
}

/// None when there is no regular file at the path itself.
pub fn size_of(path: &str) -> Option<u64> {
    let path = c_path(path).ok()?;
    // SAFETY: as above.
    unsafe {
        let mut info: libc::stat = core::mem::zeroed();
        check(libc::lstat(path.as_ptr(), &mut info)).ok()?;
        regular_size(&info)
    }
}

fn regular_size(info: &libc::stat) -> Option<u64> {
    (info.st_mode & libc::S_IFMT == libc::S_IFREG).then_some(info.st_size as u64)
}

/// Reads up to `size` bytes; fewer when the file ends before.
pub fn read(file: &Fd, size: usize) -> Result<Vec<u8>> {
    let mut bytes: Vec<u8> = Vec::with_capacity(size);
    while bytes.len() < size {
        // SAFETY: read writes into the spare capacity only, and the length grows by what it wrote.
        unsafe {
            let count = libc::read(file.0, bytes.as_mut_ptr().add(bytes.len()).cast(), size - bytes.len());
            match count {
                0 => break,
                1.. => bytes.set_len(bytes.len() + count as usize),
                _ => match errno() {
                    Errno(libc::EINTR) => {}
                    error => return Err(error),
                },
            }
        }
    }
    Ok(bytes)
}

/// Creates the file or replaces its content.
pub fn write(path: &str, mut bytes: &[u8], mode: libc::c_uint) -> Result<()> {
    let path = c_path(path)?;
    let flags = libc::O_WRONLY | libc::O_CREAT | libc::O_TRUNC | libc::O_CLOEXEC | libc::O_NOFOLLOW;
    // SAFETY: the path ends with NUL, and write reads from the slice only.
    unsafe {
        let file = Fd(check(libc::open(path.as_ptr(), flags, mode))?);
        while !bytes.is_empty() {
            let count = libc::write(file.0, bytes.as_ptr().cast(), bytes.len());
            if count >= 0 {
                bytes = &bytes[count as usize..];
            } else {
                match errno() {
                    Errno(libc::EINTR) => {}
                    error => return Err(error),
                }
            }
        }
    }
    Ok(())
}

pub fn rename(from: &str, to: &str) -> Result<()> {
    let (from, to) = (c_path(from)?, c_path(to)?);
    // SAFETY: both paths end with NUL.
    check(unsafe { libc::rename(from.as_ptr(), to.as_ptr()) }).map(|_| ())
}

/// A folder that exists already is fine.
pub fn create_dir(path: &str) -> Result<()> {
    let path = c_path(path)?;
    // SAFETY: the path ends with NUL.
    match check(unsafe { libc::mkdir(path.as_ptr(), 0o700) }) {
        Err(Errno(libc::EEXIST)) => Ok(()),
        result => result.map(|_| ()),
    }
}

/// Removes a file, or a folder with the files in it, as far as possible.
pub fn remove(path: &str) {
    let Ok(c_path) = c_path(path) else { return };
    // SAFETY: the path ends with NUL.
    unsafe {
        if libc::unlink(c_path.as_ptr()) != 0 {
            for name in list(path) {
                if let Ok(file) = CString::new(format!("{path}/{name}")) {
                    libc::unlink(file.as_ptr());
                }
            }
            libc::rmdir(c_path.as_ptr());
        }
    }
}

/// The names in a folder; none when it cannot be read.
pub fn list(path: &str) -> Vec<String> {
    let mut names = Vec::new();
    let Ok(path) = c_path(path) else { return names };
    // SAFETY: the entry is valid until the next call, and its name ends with NUL.
    unsafe {
        let dir = libc::opendir(path.as_ptr());
        if dir.is_null() {
            return names;
        }
        loop {
            let entry = libc::readdir(dir);
            if entry.is_null() {
                break;
            }
            let name = CStr::from_ptr((*entry).d_name.as_ptr()).to_string_lossy();
            if name != "." && name != ".." {
                names.push(name.into_owned());
            }
        }
        libc::closedir(dir);
    }
    names
}

pub fn process_id() -> c_int {
    // SAFETY: it has no conditions.
    unsafe { libc::getpid() }
}

/// Whether a process of the same user exists.
pub fn is_running(process: c_int) -> bool {
    // SAFETY: signal 0 only asks.
    unsafe { libc::kill(process, 0) == 0 || errno() != Errno(libc::ESRCH) }
}

/// Runs `function` on a new thread and waits for it. False when there is no thread to be had.
///
/// # Safety
/// `argument` is what `function` expects.
pub unsafe fn on_new_thread(function: extern "C" fn(*mut c_void) -> *mut c_void, argument: *mut c_void) -> bool {
    // SAFETY: the thread has ended when this returns, so the argument outlives it.
    unsafe {
        let mut thread = core::mem::zeroed();
        libc::pthread_create(&mut thread, null(), function, argument) == 0 && libc::pthread_join(thread, null_mut()) == 0
    }
}
