#!/usr/bin/env python3
"""Package Rasta's native toolchain for the current platform.

Usage: scripts/package_dist.py <version> [outdir]

Creates one versioned archive:
  <outdir>/rasta-<safe-version>-<os>-<arch>.zip

The archive contains every native executable, support files, documentation,
examples (including buildable Rust FFI sources and the host cdylib), the packaged VS Code
extension (.vsix and sources), the IntelliJ plugin zip when built, the asdf plugin, and
library jars.
"""
from __future__ import annotations

import hashlib
import platform
import re
import shutil
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))
from package_vsix import build_vsix
NATIVE_TOOLS = ("rasta", "jah", "rastac", "rasta-lsp")
LIBRARY_JARS = (
    Path("rasta-lang/target/rasta-lang.jar"),
    Path("rasta-cli/target/rasta.jar"),
    Path("rasta-lsp/target/rasta-lsp.jar"),
    Path("jah/target/jah.jar"),
    Path("rastac/target/rastac.jar"),
)
VSCODE_FILES = (
    "package.json",
    "extension.js",
    "language-configuration.json",
    "README.md",
    "syntaxes/rasta.tmLanguage.json",
)


def platform_label() -> str:
    system = platform.system().lower()
    os_name = {"linux": "linux", "darwin": "macos", "windows": "windows"}.get(system, system)
    machine = platform.machine().lower()
    arch = {
        "amd64": "x86_64",
        "x86_64": "x86_64",
        "arm64": "arm64",
        "aarch64": "arm64",
    }.get(machine, machine)
    return f"{os_name}-{arch}"


def exe_suffix() -> str:
    return ".exe" if platform.system().lower() == "windows" else ""


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def write_checksums(outdir: Path) -> Path:
    lines = []
    archives = sorted(
        [*outdir.glob("*.zip"), *outdir.glob("*.vsix")],
        key=lambda p: p.name,
    )
    for archive in archives:
        lines.append(f"{sha256(archive)}  {archive.name}")
    target = outdir / "SHA256SUMS"
    target.write_text("\n".join(lines) + ("\n" if lines else ""), encoding="utf-8")
    return target


def copy_executable(source: Path, destination: Path) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, destination)
    if platform.system().lower() != "windows":
        destination.chmod(0o755)


def main() -> int:
    if len(sys.argv) >= 2 and sys.argv[1] == "--checksums":
        outdir = Path(sys.argv[2]) if len(sys.argv) >= 3 else ROOT / "dist"
        if not outdir.is_absolute():
            outdir = ROOT / outdir
        outdir.mkdir(parents=True, exist_ok=True)
        target = write_checksums(outdir)
        print(target)
        return 0
    if len(sys.argv) < 2 or len(sys.argv) > 3:
        print("usage: scripts/package_dist.py <version> [outdir]", file=sys.stderr)
        return 2
    version = sys.argv[1]
    outdir = Path(sys.argv[2]) if len(sys.argv) == 3 else ROOT / "dist"
    if not outdir.is_absolute():
        outdir = ROOT / outdir
    outdir.mkdir(parents=True, exist_ok=True)
    safe_version = re.sub(r"[/+]", "-", version)
    label = platform_label()
    suffix = exe_suffix()

    native_bin = ROOT / "build" / "native" / label / "bin"
    missing = [str(native_bin / (tool + suffix)) for tool in NATIVE_TOOLS
               if not (native_bin / (tool + suffix)).is_file()]
    if missing:
        print(
            "package-dist: missing native executables: " + ", ".join(missing) +
            ". Run: python3 scripts/build_native.py",
            file=sys.stderr,
        )
        return 1
    missing_jars = [str(ROOT / jar) for jar in LIBRARY_JARS if not (ROOT / jar).is_file()]
    if missing_jars:
        print(
            "package-dist: missing jars: " + ", ".join(missing_jars) +
            ". Run: mvn package",
            file=sys.stderr,
        )
        return 1

    top_name = f"rasta-{safe_version}-{label}"
    archive_path = outdir / f"{top_name}.zip"
    if archive_path.exists():
        archive_path.unlink()
    vsix = build_vsix(version, outdir)

    with tempfile.TemporaryDirectory(prefix=".rasta-package-", dir=str(outdir)) as temp_name:
        stage = Path(temp_name)
        root = stage / top_name
        (root / "bin").mkdir(parents=True)
        (root / "lib").mkdir(parents=True)
        (root / "doc").mkdir(parents=True)
        (root / "examples").mkdir(parents=True)
        (root / "rasta-vscode").mkdir(parents=True)

        for tool in NATIVE_TOOLS:
            copy_executable(native_bin / (tool + suffix), root / "bin" / (tool + suffix))
        for jar in LIBRARY_JARS:
            shutil.copy2(ROOT / jar, root / "lib" / jar.name)
        shutil.copy2(ROOT / "README.md", root / "README.md")
        shutil.copy2(ROOT / "Jahfile", root / "Jahfile")
        shutil.copy2(vsix, root / vsix.name)
        for extra in sorted(outdir.glob("rasta-intellij-*.zip")):
            if extra.is_file():
                shutil.copy2(extra, root / extra.name)
        asdf_dir = ROOT / "asdf-rasta"
        if asdf_dir.is_dir():
            for path in sorted(asdf_dir.rglob("*")):
                if path.is_file():
                    relative = path.relative_to(asdf_dir)
                    destination = root / "asdf-rasta" / relative
                    destination.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copy2(path, destination)
                    if relative.parts and relative.parts[0] == "bin":
                        destination.chmod(0o755)
        for doc in sorted((ROOT / "doc").glob("*.md")):
            shutil.copy2(doc, root / "doc" / doc.name)
        for example in sorted((ROOT / "examples").rglob("*.rasta")):
            relative_example = example.relative_to(ROOT / "examples")
            destination = root / "examples" / relative_example
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(example, destination)
        rust_source = ROOT / "examples" / "rust-ffi" / "native"
        for relative in ("Cargo.toml", "src/lib.rs", "include/rasta_ffi.h"):
            source = rust_source / relative
            if source.is_file():
                destination = root / "examples" / "rust-ffi" / "native" / relative
                destination.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(source, destination)
        rust_release = ROOT / "examples" / "rust-ffi" / "native" / "target" / "release"
        if rust_release.is_dir():
            for library in sorted(rust_release.iterdir()):
                if library.is_file() and library.suffix in (".so", ".dylib", ".dll"):
                    destination = root / "examples" / "rust-ffi" / "native" / "target" / "release" / library.name
                    destination.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copy2(library, destination)
        for relative in VSCODE_FILES:
            source = ROOT / "rasta-vscode" / relative
            destination = root / "rasta-vscode" / relative
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(source, destination)
        (root / "VERSION").write_text(version + "\n", encoding="utf-8")

        with zipfile.ZipFile(archive_path, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            for path in sorted(root.rglob("*")):
                if path.is_file():
                    arcname = str(path.relative_to(stage))
                    archive.write(path, arcname)

    for installer in ("install.sh", "install.ps1"):
        source = ROOT / "scripts" / installer
        if source.is_file():
            shutil.copy2(source, outdir / installer)

    checksums = write_checksums(outdir)
    print(f"Packaged Rasta {version} for {label} into {archive_path}")
    print(archive_path)
    print(checksums)
    return 0


if __name__ == "__main__":
    sys.exit(main())
