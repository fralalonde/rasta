#!/usr/bin/env python3
"""Compile and package the Rasta IntelliJ plugin without Gradle.

Usage: scripts/build_intellij.py <version> [outdir]

Requires an IntelliJ SDK layout (lib/*.jar and lib/modules/*.jar). Set
INTELLIJ_HOME or IDEA_HOME to the IDE installation, or let the script find a
standard local installation.
"""
from __future__ import annotations

import json
import os
import platform
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parent.parent
PLUGIN_DIR = ROOT / "rasta-intellij"
PLUGIN_NAME = "rasta-intellij"


def package_version(version: str) -> str:
    raw = version[1:] if version.startswith("v") else version
    if re.fullmatch(r"\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?", raw):
        return raw
    safe = re.sub(r"[^0-9A-Za-z.-]+", "-", raw).strip("-.") or "0.0.0"
    return f"0.0.0-snapshot.{safe}"


def sdk_candidates() -> list[Path]:
    candidates: list[Path] = []
    for key in ("INTELLIJ_HOME", "IDEA_HOME"):
        value = os.environ.get(key)
        if value:
            candidates.append(Path(value).expanduser())
    local = Path.home() / ".local" / "share" / "JetBrains"
    toolbox = local / "Toolbox" / "apps" / "intellij-idea-ultimate"
    candidates.append(toolbox)
    for parent in (
        local,
        Path.home() / "Apps",
        Path("/opt"),
        Path("/usr/local"),
    ):
        if parent.is_dir():
            try:
                candidates.extend(sorted(parent.glob("idea-*"), reverse=True))
                candidates.extend(sorted(parent.glob("intellij-idea-*"), reverse=True))
            except OSError:
                pass
    return candidates


def is_sdk(home: Path) -> bool:
    lib = home / "lib"
    return lib.is_dir() and any(lib.glob("*.jar"))


def find_sdk() -> Path:
    for candidate in sdk_candidates():
        try:
            resolved = candidate.resolve()
        except OSError:
            continue
        if is_sdk(resolved):
            return resolved
    raise SystemExit(
        "build-intellij: IntelliJ SDK not found. Set INTELLIJ_HOME/IDEA_HOME to an "
        "IntelliJ installation containing lib/*.jar."
    )


def sdk_classpath(home: Path) -> str:
    jars: list[Path] = []
    lib = home / "lib"
    jars.extend(sorted(lib.glob("*.jar")))
    modules = lib / "modules"
    if modules.is_dir():
        jars.extend(sorted(modules.glob("*.jar")))
    ext = lib / "ext"
    if ext.is_dir():
        jars.extend(sorted(ext.glob("*.jar")))
    if not jars:
        raise SystemExit(f"build-intellij: no jars found under {lib}")
    return os.pathsep.join(str(path) for path in jars)


def sdk_major_build(home: Path) -> int:
    build_file = home / "build.txt"
    if build_file.is_file():
        match = re.search(r"(\d{3})", build_file.read_text(encoding="utf-8", errors="ignore"))
        if match:
            return int(match.group(1))
    return 262


def stamp_plugin_xml(version: str, modern_dap: bool) -> bytes:
    text = (PLUGIN_DIR / "src" / "main" / "resources" / "META-INF" / "plugin.xml").read_text(
        encoding="utf-8")
    text = re.sub(r"<version>[^<]*</version>", f"<version>{escape(package_version(version))}</version>",
                  text, count=1)
    if modern_dap:
        text = text.replace('since-build="243" until-build="263.*"',
                            'since-build="262" until-build="263.*"')
        marker = '<platform.dap.debugAdapterSupportProvider\n                  implementation="rasta.intellij.RastaDapSupportProvider"/>'
        replacement = marker + '\n        <platform.dap.launchArgumentsProvider\n                  implementation="rasta.intellij.RastaDapLaunchArgumentsProvider"/>'
        if marker not in text:
            raise SystemExit("build-intellij: DAP extension marker missing from plugin.xml")
        text = text.replace(marker, replacement, 1)
    else:
        text = text.replace('since-build="243" until-build="263.*"',
                            'since-build="243" until-build="261.*"')
    return text.encode("utf-8")


def build_plugin(version: str, outdir: Path) -> Path:
    sdk = find_sdk()
    outdir.mkdir(parents=True, exist_ok=True)
    output = outdir / f"{PLUGIN_NAME}-{package_version(version)}.zip"
    with tempfile.TemporaryDirectory(prefix="rasta-intellij-build-") as temp_name:
        build = Path(temp_name)
        classes = build / "classes"
        classes.mkdir()
        resources = build / "resources"
        shutil.copytree(PLUGIN_DIR / "src" / "main" / "resources", resources)
        license_path = ROOT / "LICENSE"
        if license_path.is_file():
            (resources / "META-INF").mkdir(parents=True, exist_ok=True)
            shutil.copy2(license_path, resources / "META-INF" / "LICENSE")
        modern_dap = sdk_major_build(sdk) >= 262
        (resources / "META-INF" / "plugin.xml").write_bytes(stamp_plugin_xml(version, modern_dap))
        variant = "java26" if modern_dap else "java24"
        sources = sorted((PLUGIN_DIR / "src" / "main" / "java").rglob("*.java"))
        sources += sorted((PLUGIN_DIR / "src" / "main" / variant).rglob("*.java"))
        if not sources:
            raise SystemExit("build-intellij: no Java sources found")
        command = [
            "javac", "--release", "17", "-encoding", "UTF-8",
            "-cp", sdk_classpath(sdk),
            "-d", str(classes),
            *[str(source) for source in sources],
        ]
        proc = subprocess.run(command)
        if proc.returncode != 0:
            raise SystemExit("build-intellij: javac failed")
        jar_path = build / f"{PLUGIN_NAME}.jar"
        jar_command = [
            "jar", "--create", "--file", str(jar_path),
            "-C", str(classes), ".", "-C", str(resources), ".",
        ]
        proc = subprocess.run(jar_command)
        if proc.returncode != 0:
            raise SystemExit("build-intellij: jar failed")
        with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            info = zipfile.ZipInfo(f"{PLUGIN_NAME}/lib/{PLUGIN_NAME}.jar",
                                   date_time=(1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            archive.writestr(info, jar_path.read_bytes())
            license_path = ROOT / "LICENSE"
            if license_path.is_file():
                info = zipfile.ZipInfo(f"{PLUGIN_NAME}/LICENSE", date_time=(1980, 1, 1, 0, 0, 0))
                info.compress_type = zipfile.ZIP_DEFLATED
                info.external_attr = 0o644 << 16
                archive.writestr(info, license_path.read_bytes())
    return output


def main() -> int:
    if len(sys.argv) < 2 or len(sys.argv) > 3 or sys.argv[1] in ("-h", "--help"):
        print("usage: scripts/build_intellij.py <version> [outdir]", file=sys.stderr)
        return 0 if len(sys.argv) == 2 and sys.argv[1] in ("-h", "--help") else 2
    version = sys.argv[1]
    outdir = Path(sys.argv[2]) if len(sys.argv) == 3 else ROOT / "dist"
    if not outdir.is_absolute():
        outdir = ROOT / outdir
    output = build_plugin(version, outdir)
    print(output)
    return 0


if __name__ == "__main__":
    sys.exit(main())
