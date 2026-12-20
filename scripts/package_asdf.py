#!/usr/bin/env python3
"""Package the asdf plugin for Rasta.

Usage: scripts/package_asdf.py <version> [outdir]
"""
from __future__ import annotations

import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PLUGIN_DIR = ROOT / "asdf-rasta"


def package_version(version: str) -> str:
    raw = version[1:] if version.startswith("v") else version
    if re.fullmatch(r"\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?", raw):
        return raw
    safe = re.sub(r"[^0-9A-Za-z.-]+", "-", raw).strip("-.") or "0.0.0"
    return f"0.0.0-snapshot.{safe}"


def build_asdf(version: str, outdir: Path) -> Path:
    outdir.mkdir(parents=True, exist_ok=True)
    output = outdir / f"asdf-rasta-{package_version(version)}.zip"
    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        for path in sorted(PLUGIN_DIR.rglob("*")):
            if not path.is_file():
                continue
            relative = path.relative_to(PLUGIN_DIR).as_posix()
            info = zipfile.ZipInfo(relative, date_time=(1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            executable = path.parent.name == "bin" or path.suffix == ".sh"
            info.external_attr = ((0o755 if executable else 0o644) << 16)
            archive.writestr(info, path.read_bytes())
        license_path = ROOT / "LICENSE"
        if license_path.is_file():
            info = zipfile.ZipInfo("LICENSE", date_time=(1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            archive.writestr(info, license_path.read_bytes())
    return output


def main() -> int:
    if len(sys.argv) < 2 or len(sys.argv) > 3 or sys.argv[1] in ("-h", "--help"):
        print("usage: scripts/package_asdf.py <version> [outdir]", file=sys.stderr)
        return 0 if len(sys.argv) == 2 and sys.argv[1] in ("-h", "--help") else 2
    version = sys.argv[1]
    outdir = Path(sys.argv[2]) if len(sys.argv) == 3 else ROOT / "dist"
    if not outdir.is_absolute():
        outdir = ROOT / outdir
    print(build_asdf(version, outdir))
    return 0


if __name__ == "__main__":
    sys.exit(main())
