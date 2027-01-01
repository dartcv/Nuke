#!/usr/bin/env python3
"""Builds libnuke_zygisk.so (docs/04 section 7.4), libnuke_guard.so (section 9) and libnuke_risk.so (docs/11 section 8), or
tests their Rust parts with --test.

The SDK comes from sdk.dir in local.properties or ANDROID_HOME, and needs the NDK and CMake that
native/third_party.lock.json names. Cargo comes from cargo.dir in local.properties, PATH or ~/.cargo/bin.
"""

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
CRATE = ROOT / "native/zygisk"
GUARD = ROOT / "native/guard"
RISK = ROOT / "native/risk"
WORK = ROOT / "build/native"
DEPS = WORK / "deps"
TARGET = "aarch64-linux-android"
ABI = "arm64-v8a"
API = 27
LIBRARY = "libnuke_zygisk.so"
GUARD_LIBRARY = "libnuke_guard.so"
RISK_LIBRARY = "libnuke_risk.so"
# The one function that each library exports; shim/CMakeLists.txt names them, too.
ENTRIES = {
    LIBRARY: "zygisk_module_entry",
    GUARD_LIBRARY: "Java_me_dartcv_nuke_loader_SignatureGuard_verify",
    RISK_LIBRARY: "Java_me_dartcv_nuke_assembly_DeviceCheck_scan",
}
SYSTEM_LIBRARIES = {"libc.so", "libdl.so", "liblog.so", "libm.so", "libz.so"}
RUST_LIBRARY = "libnuke_zygisk_rust.a"
RUST_DEBUG_LIBRARY = "libnuke_zygisk_rust_debug.a"
RUST_GUARD_LIBRARY = "libnuke_guard_rust.a"
RUST_RISK_LIBRARY = "libnuke_risk_rust.a"


def run(*command, **options):
    command = [str(it) for it in command]
    result = subprocess.run(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, **options)
    if result.returncode != 0:
        sys.exit(f"{result.stdout}\nFailed ({result.returncode}): {' '.join(command)}")
    return result.stdout


def properties(path):
    lines = path.read_text().splitlines() if path.is_file() else []
    pairs = (line.split("=", 1) for line in lines if "=" in line and not line.lstrip().startswith("#"))
    return {key.strip(): value.strip().replace("\\:", ":").replace("\\\\", "\\") for key, value in pairs}


def sdk_dir(local):
    path = local.get("sdk.dir") or os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not path:
        sys.exit("Set sdk.dir in local.properties, or ANDROID_HOME")
    return Path(path)


def cargo(crate, local, *arguments):
    """Runs cargo with the host scope, which src/scope.rs compiles in."""
    places = [local.get("cargo.dir"), *os.environ.get("PATH", "").split(os.pathsep), Path.home() / ".cargo/bin"]
    program = shutil.which("cargo", path=os.pathsep.join(str(it) for it in places if it))
    if not program:
        sys.exit("cargo was not found; install Rust (native/zygisk/rust-toolchain.toml) or set cargo.dir in local.properties")
    scope = properties(ROOT / "app/host-scope.properties")
    env = {
        **os.environ,
        "PATH": os.pathsep.join([str(Path(program).parent), os.environ.get("PATH", "")]),
        "CARGO_TARGET_DIR": str(WORK / "cargo"),
        "NUKE_HOST_PACKAGE": scope["package"],
        "NUKE_HOST_EXCLUDED": scope["excluded"],
    }
    return run(program, *arguments, cwd=crate, env=env)


def fetch(sources, offline):
    """Outer repositories come first in the lock file, since others are checked out inside of them."""
    for name, source in sources.items():
        folder, revision = DEPS / name, source["revision"]
        if not (folder / ".git").exists():
            run("git", "init", "-q", folder)
        head = subprocess.run(["git", "-C", folder, "rev-parse", "-q", "--verify", "HEAD"], capture_output=True, text=True)
        if head.stdout.strip() == revision:
            continue
        if offline:
            sys.exit(f"{name} is not at {revision}; run once without --offline")
        for attempt in range(5):
            result = subprocess.run(["git", "-C", folder, "fetch", "-q", "--depth=1", source["url"], revision])
            if result.returncode == 0:
                break
        run("git", "-C", folder, "checkout", "-q", "--detach", revision)
    for name in sources:
        # A nested repository shows up as untracked or as another revision; only changed files matter.
        changed = run("git", "-C", DEPS / name, "diff", "--name-only", "--ignore-submodules=all", "HEAD")
        if changed.strip():
            sys.exit(f"Changed files in {name}:\n{changed}")


def tool(folder, name):
    path = folder / name
    if not path.exists():
        sys.exit(f"Missing: {path}; install the NDK and CMake named in native/third_party.lock.json")
    return path


def build(lock, local, offline):
    sdk = sdk_dir(local)
    ndk, cmake_bin = sdk / "ndk" / lock["ndk"], sdk / "cmake" / lock["cmake"] / "bin"
    toolchain = tool(ndk, "build/cmake/android.toolchain.cmake")
    cmake, ninja = tool(cmake_bin, "cmake"), tool(cmake_bin, "ninja")
    readelf = tool(ndk, "toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf")
    fetch(lock["sources"], offline)

    def rust(crate, name, *options):
        cargo(crate, local, *options[:1], "--release", "--locked", "--target", TARGET, *(["--offline"] if offline else []), *options[1:])
        shutil.copyfile(WORK / "cargo" / TARGET / f"release/libnuke_{crate.name}.a", WORK / name)
        return WORK / name

    # Debug builds never check the signature. That is decided here, so nothing in the APK can switch the check off.
    debug = rust(CRATE, RUST_DEBUG_LIBRARY, "build")
    release = rust(CRATE, RUST_LIBRARY, "build", "--features", "verify")
    guard = rust(GUARD, RUST_GUARD_LIBRARY, "rustc", "--features", "jni", "--crate-type", "staticlib")
    risk = rust(RISK, RUST_RISK_LIBRARY, "rustc", "--features", "jni", "--crate-type", "staticlib")

    output = WORK / ABI
    run(cmake, "-S", CRATE / "shim", "-B", output, "-G", "Ninja", f"-DCMAKE_MAKE_PROGRAM={ninja}",
        f"-DCMAKE_TOOLCHAIN_FILE={toolchain}", f"-DANDROID_ABI={ABI}", f"-DANDROID_PLATFORM=android-{API}",
        "-DANDROID_STL=c++_static", "-DCMAKE_BUILD_TYPE=MinSizeRel", f"-DDEPS_DIR={DEPS}", f"-DRUST_LIBRARY={release}",
        f"-DRUST_DEBUG_LIBRARY={debug}", f"-DGUARD_LIBRARY={guard}", f"-DRISK_LIBRARY={risk}")
    run(cmake, "--build", output, "--target", "nuke_zygisk", "nuke_zygisk_debug", "nuke_guard", "nuke_risk")
    # By their places in the folders that --out names.
    libraries = {f"release/zygisk/{ABI}": output / LIBRARY, f"debug/zygisk/{ABI}": output / "debug" / LIBRARY,
                 f"release-jni/{ABI}/{GUARD_LIBRARY}": output / GUARD_LIBRARY,
                 **{f"{it}-jni/{ABI}/{RISK_LIBRARY}": output / RISK_LIBRARY for it in ("debug", "release")}}
    problems = [f"{library}: {it}" for library in libraries.values() for it in check(readelf, library, ENTRIES[library.name])]
    if problems:
        sys.exit("\n".join(problems))
    return libraries


def check(readelf, library, entry):
    problems = []
    exports = [line.split()[-1] for line in run(readelf, "-W", "--dyn-symbols", library).splitlines()
               if re.search(r"\s(GLOBAL|WEAK)\s+DEFAULT\s+\d+\s", line)]
    if exports != [entry]:
        problems.append(f"exports {exports}")
    needed = set(re.findall(r"\(NEEDED\).*\[(.*)]", run(readelf, "-d", library)))
    if not needed <= SYSTEM_LIBRARIES:
        problems.append(f"needs {sorted(needed - SYSTEM_LIBRARIES)}")
    loads = [line.split() for line in run(readelf, "-W", "-l", library).splitlines() if line.split()[:1] == ["LOAD"]]
    if not loads or any(int(load[-1], 16) < 0x4000 for load in loads):
        problems.append("a LOAD segment is not aligned to 16 KiB")
    return problems


def export_relink(lock, target):
    """What the LGPL asks for: with this, anybody can link the library again with other versions of LSPlant."""
    if target.exists() and any(target.iterdir()):
        sys.exit(f"{target} is not empty")
    ignored = shutil.ignore_patterns(".git")
    shutil.copytree(CRATE / "shim", target / "shim")
    shutil.copy(WORK / RUST_LIBRARY, target)
    shutil.copy(ROOT / "native/third_party.lock.json", target)
    for name in lock["sources"]:
        if "/" not in name:
            shutil.copytree(DEPS / name, target / "deps" / name, ignore=ignored, symlinks=True)
    (target / "README.txt").write_text(f"""Links {LIBRARY} again, for example after a change in deps/lsplant (LGPL-3.0).

cmake -S shim -B out -G Ninja \\
  -DCMAKE_TOOLCHAIN_FILE=$ANDROID_HOME/ndk/{lock["ndk"]}/build/cmake/android.toolchain.cmake \\
  -DANDROID_ABI={ABI} -DANDROID_PLATFORM=android-{API} -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=MinSizeRel \\
  -DDEPS_DIR=$PWD/deps -DRUST_LIBRARY=$PWD/{RUST_LIBRARY}
cmake --build out --target nuke_zygisk

Then replace zygisk/{ABI}.so in the installed module's folder with out/{LIBRARY}.
""")


def unguarded(apk):
    """What a release APK lacks for checking its own signature."""
    with zipfile.ZipFile(apk) as archive:
        names = archive.namelist()
        # An error text of native/guard, which the library for debug does not contain.
        if b"another certificate" not in archive.read(f"zygisk/{ABI}"):
            yield f"zygisk/{ABI} is the library for debug"
        if f"lib/{ABI}/{GUARD_LIBRARY}" not in names:
            yield f"lib/{ABI}/{GUARD_LIBRARY} is missing"


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, help="copy the libraries to OUT/{debug,release} and OUT/{debug,release}-jni")
    parser.add_argument("--offline", action="store_true", help="download nothing")
    parser.add_argument("--export-relink", type=Path, metavar="DIR", help="write what linking again needs to DIR")
    parser.add_argument("--test", action="store_true", help="run the tests and clippy instead")
    parser.add_argument("--check-apk", type=Path, metavar="APK", help="run the signature check on a release APK instead")
    arguments = parser.parse_args()
    lock = json.loads((ROOT / "native/third_party.lock.json").read_text())
    local = properties(ROOT / "local.properties")
    if arguments.test:
        print(*(cargo(it, local, "test", "--locked", "--quiet") for it in (GUARD, RISK)), cargo(CRATE, local, "test", "--locked", "--quiet", "--features", "verify"))
        for crate, features in ((CRATE, []), (CRATE, ["--features", "verify"]), (GUARD, ["--features", "jni"]), (RISK, ["--features", "jni"])):
            cargo(crate, local, "clippy", "--locked", "--release", "--target", TARGET, *features, "--", "-D", "warnings")
        return
    if arguments.check_apk:
        problems = list(unguarded(arguments.check_apk))
        if problems:
            sys.exit("\n".join(problems))
        print(cargo(GUARD, local, "run", "--locked", "--quiet", "--example", "check", "--", arguments.check_apk.resolve()))
        return
    libraries = build(lock, local, arguments.offline)
    for place, library in libraries.items():
        if arguments.out:
            (arguments.out / place).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(library, arguments.out / place)
        print(f"{place}: {library.stat().st_size} B")
    if arguments.export_relink:
        export_relink(lock, arguments.export_relink)


if __name__ == "__main__":
    main()
