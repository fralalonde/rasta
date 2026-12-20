#!/usr/bin/env python3
"""Download and extract only the libraries needed to compile the IntelliJ plugin.

Usage: scripts/fetch_intellij_sdk.py [version] [target-dir]
"""
from __future__ import annotations

import os
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

DEFAULT_VERSION = "2024.3.5"


def main() -> int:
    version = sys.argv[1] if len(sys.argv) >= 2 else DEFAULT_VERSION
    target = Path(sys.argv[2]) if len(sys.argv) >= 3 else Path("/opt") / f"ideaIC-{version}"
    target = target.expanduser()
    if (target / "lib").is_dir() and any((target / "lib").glob("*.jar")):
        print(f"fetch-intellij-sdk: {target} already has IntelliJ libraries")
        return 0
    url = ("https://www.jetbrains.com/intellij-repository/releases/com/jetbrains/"
           f"intellij/idea/ideaIC/{version}/ideaIC-{version}.zip")
    target.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="rasta-idea-sdk-") as temp_name:
        archive = Path(temp_name) / "ideaIC.zip"
        print(f"fetch-intellij-sdk: downloading {url}", flush=True)
        command = ["curl", "-fL", "--retry", "3", "--silent", "--show-error", "-o", str(archive), url]
        if subprocess.run(command).returncode != 0:
            print("fetch-intellij-sdk: download failed", file=sys.stderr)
            return 1
        print("fetch-intellij-sdk: extracting lib/", flush=True)
        with zipfile.ZipFile(archive) as zip_file:
            entries = zip_file.infolist()
            lib_prefix = None
            build_name = None
            for info in entries:
                name = info.filename
                if name.startswith("lib/"):
                    lib_prefix = "lib/"
                    break
                parts = name.split("/")
                if len(parts) >= 2 and parts[1] == "lib":
                    lib_prefix = parts[0] + "/lib/"
                    break
            for info in entries:
                if info.is_dir():
                    continue
                name = info.filename
                if lib_prefix is not None and name.startswith(lib_prefix):
                    relative = name[len(lib_prefix):]
                    if not relative:
                        continue
                    destination = target / "lib" / relative
                    destination.parent.mkdir(parents=True, exist_ok=True)
                    with zip_file.open(info) as source, destination.open("wb") as sink:
                        shutil.copyfileobj(source, sink)
                elif name == "build.txt" or (lib_prefix is not None
                        and name == lib_prefix[:-4] + "build.txt"):
                    build_name = name
                    destination = target / "build.txt"
                    with zip_file.open(info) as source, destination.open("wb") as sink:
                        shutil.copyfileobj(source, sink)
            if lib_prefix is None:
                print("fetch-intellij-sdk: archive did not contain lib/", file=sys.stderr)
                return 1
            if build_name is None:
                (target / "build.txt").write_text(f"IU-{version}\n", encoding="utf-8")
    if not any((target / "lib").glob("*.jar")):
        print("fetch-intellij-sdk: extracted lib/ is empty", file=sys.stderr)
        return 1
    print(f"fetch-intellij-sdk: ready at {target}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
