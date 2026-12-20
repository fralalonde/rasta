#!/usr/bin/env python3
"""Build the example Rust cdylib used by Rasta's native Rust FFI slice."""
from __future__ import annotations

import json
import os
import platform
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CRATE = ROOT / "examples" / "rust-ffi" / "native"


def is_windows() -> bool:
    return (os.name == "nt" or platform.system().lower() == "windows"
            or os.environ.get("OS", "").lower() == "windows_nt")


def library_names() -> tuple[str, ...]:
    system = platform.system().lower()
    if system == "darwin":
        return ("librasta_ffi_example.dylib",)
    if is_windows():
        return ("rasta_ffi_example.dll",)
    return ("librasta_ffi_example.so",)


def windows_linker(env: dict[str, str]) -> Path | None:
    roots = []
    for key in ("VCToolsInstallDir", "VCINSTALLDIR", "VSINSTALLDIR"):
        value = env.get(key)
        if value:
            roots.append(Path(value))
    for base in roots:
        for pattern in (
            "bin/Hostx64/x64/link.exe",
            "bin/HostX64/x64/link.exe",
            "Tools/MSVC/*/bin/Hostx64/x64/link.exe",
            "VC/Tools/MSVC/*/bin/Hostx64/x64/link.exe",
        ):
            matches = sorted(base.glob(pattern))
            if matches:
                return matches[-1]
    for key, value in env.items():
        if key.upper() == "PATH":
            for entry in value.split(os.pathsep):
                if not entry:
                    continue
                candidate = Path(entry) / "link.exe"
                if not candidate.is_file():
                    candidate = Path(entry) / "link.exe"
                if candidate.is_file() and "git" not in str(candidate).lower():
                    return candidate
    return None


def main() -> int:
    cargo = os.environ.get("CARGO") or shutil.which("cargo")
    if not cargo:
        print("build-rust-ffi: cargo is required to build examples/rust-ffi/native", file=sys.stderr)
        return 1
    env = dict(os.environ)
    extra = []
    if is_windows():
        linker = windows_linker(env)
        if linker:
            print(f"build-rust-ffi: using MSVC linker {linker}", flush=True)
            env["CARGO_TARGET_X86_64_PC_WINDOWS_MSVC_LINKER"] = str(linker)
            extra = ["--config", f"target.x86_64-pc-windows-msvc.linker={json.dumps(str(linker))}"]
        else:
            print("build-rust-ffi: warning: MSVC link.exe was not located", file=sys.stderr)
    command = [cargo, "build", "--release", "--locked", *extra,
               "--manifest-path", str(CRATE / "Cargo.toml")]
    proc = subprocess.run(command, cwd=str(CRATE), env=env)
    if proc.returncode != 0:
        return proc.returncode
    release = CRATE / "target" / "release"
    for name in library_names():
        candidate = release / name
        if candidate.is_file():
            print(f"build-rust-ffi: built {candidate}")
            return 0
    print("build-rust-ffi: cargo finished but no cdylib was found in " + str(release),
          file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main())
