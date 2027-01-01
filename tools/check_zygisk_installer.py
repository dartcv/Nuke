#!/usr/bin/env python3
"""Runs the APK's customize.sh in a temporary folder, with stand-ins for the root manager's functions.

It shows that the script and the APK fit together, not that a root manager accepts them.
"""

import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import zipfile

SHELL = """
ui_print() { echo "$1"; }
abort() { echo "$1"; exit 1; }
set_perm_recursive() { echo "permissions $*"; }
. "$SCRIPT"
"""
# The script has unzip from the root manager's busybox; a build machine may have none.
UNZIP = f"""#!{sys.executable} -I
import sys, zipfile
option, path, *names = sys.argv[1:]
with zipfile.ZipFile(path) as archive:
    if option == "-l":
        print("\\n".join(f"{{it.file_size:9}}  2026-01-01 00:00   {{it.filename}}" for it in archive.infolist()))
    elif option == "-p":
        for name in names:
            if name not in archive.namelist():
                sys.exit(11)
            sys.stdout.buffer.write(archive.read(name))
    else:
        sys.exit(f"unzip {{option}}")
"""
DEVICE = {"BOOTMODE": "true", "API": "27", "ARCH": "arm64"}


def install(apk, folder, **device):
    module = folder / "module"
    module.mkdir()
    script, unzip = folder / "customize.sh", folder / "bin/unzip"
    with zipfile.ZipFile(apk) as archive:
        script.write_bytes(archive.read("customize.sh"))
    unzip.parent.mkdir()
    unzip.write_text(UNZIP)
    unzip.chmod(0o755)
    env = {**DEVICE, **device, "PATH": f"{unzip.parent}{os.pathsep}{os.environ['PATH']}",
           "MODPATH": str(module), "ZIPFILE": str(apk), "SCRIPT": str(script)}
    result = subprocess.run(["sh", "-c", SHELL], env=env, capture_output=True, text=True)
    files = {str(it.relative_to(module)): it.read_bytes() for it in module.rglob("*") if it.is_file()}
    return result, files


def expected(apk):
    with zipfile.ZipFile(apk) as archive:
        entries = {"module.prop": "module.prop", "zygisk/arm64-v8a.so": "zygisk/arm64-v8a",
                   "natives/libdexkit.so": "lib/arm64-v8a/libdexkit.so"}
        entries |= {f"payload/{it}": it for it in archive.namelist() if re.fullmatch(r"classes\d*\.dex", it)}
        return {path: archive.read(entry) for path, entry in entries.items()} | {"payload/module.apk": apk.read_bytes()}


def without(apk, folder, name):
    """A copy of the APK that lacks one entry."""
    copy = folder / "damaged.apk"
    with zipfile.ZipFile(apk) as source, zipfile.ZipFile(copy, "w") as target:
        for entry in source.infolist():
            if entry.filename != name:
                target.writestr(entry.filename, source.read(entry))
    return copy


def problems(apk):
    with tempfile.TemporaryDirectory() as folder:
        result, files = install(apk, Path(folder))
        if result.returncode != 0:
            yield f"the installation failed: {result.stdout}{result.stderr}"
        wanted = expected(apk)
        for path in sorted(files.keys() | wanted.keys()):
            if files.get(path) != wanted.get(path):
                yield f"{path} is {'not expected' if path not in wanted else 'missing' if path not in files else 'different'}"
        prop = dict(line.split("=", 1) for line in files.get("module.prop", b"").decode().splitlines())
        if not re.fullmatch(r"[a-zA-Z][a-zA-Z0-9._-]+", prop.get("id", "")) or not prop.get("versionCode", "").isdigit():
            yield f"module.prop is not valid: {prop}"
        if "permissions" not in result.stdout:
            yield "no permissions are set"
    for device in ({"API": "26"}, {"ARCH": "arm"}, {"BOOTMODE": "false"}):
        with tempfile.TemporaryDirectory() as folder:
            result, files = install(apk, Path(folder), **device)
            if result.returncode == 0 or files:
                yield f"it installs with {device}"
    for entry in ("zygisk/arm64-v8a", "lib/arm64-v8a/libdexkit.so", "classes.dex", "module.prop"):
        with tempfile.TemporaryDirectory() as folder:
            result, _ = install(without(apk, Path(folder), entry), Path(folder))
            if result.returncode == 0:
                yield f"it installs without {entry}"


def main():
    if len(sys.argv) != 2:
        sys.exit("Usage: check_zygisk_installer.py APK")
    found = list(problems(Path(sys.argv[1]).resolve()))
    if found:
        sys.exit("\n".join(found))
    print("The installer works")


if __name__ == "__main__":
    main()
