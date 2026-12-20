#!/usr/bin/env python3
"""Build the example Rust cdylib used by Rasta's native Rust FFI slice."""
from __future__ import annotations

import os
import platform
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CRATE = ROOT / "examples" / "rust-ffi" / "native"


def library_names() -> tuple[str, ...]:
    system = platform.system().lower()
    if system == "darwin":
        return ("librasta_ffi_example.dylib",)
    if system == "windows":
        return ("rasta_ffi_example.dll",)
    return ("librasta_ffi_example.so",)


def main() -> int:
    cargo = os.environ.get("CARGO") or shutil.which("cargo")
    if not cargo:
        print("build-rust-ffi: cargo is required to build examples/rust-ffi/native", file=sys.stderr)
        return 1
    env = dict(os.environ)
    if os.name == "nt" and not env.get("CARGO_TARGET_X86_64_PC_WINDOWS_MSVC_LINKER"):
        vctools = env.get("VCToolsInstallDir")
        if vctools:
            for host in ("Hostx64", "Hostx86"):
                candidate = Path(vctools) / "bin" / host / "x64" / "link.exe"
                if candidate.is_file():
                    env["CARGO_TARGET_X86_64_PC_WINDOWS_MSVC_LINKER"] = str(candidate)
                    break
    command = [cargo, "build", "--release", "--locked",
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
