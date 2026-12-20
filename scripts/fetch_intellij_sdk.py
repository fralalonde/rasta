#!/usr/bin/env python3
"""Download the IntelliJ SDK libraries needed to compile the Rasta plugin.

Usage: scripts/fetch_intellij_sdk.py [version] [target-dir]

Downloads the Community platform zip for the public libs, then range-fetches the
small DAP runtime jars from the matching Ultimate zip (the DAP API is shipped in
IntelliJ IDEA Ultimate). Only `lib/` plus `build.txt` are extracted.
"""
from __future__ import annotations

import os
import shutil
import struct
import subprocess
import sys
import re
import subprocess
import tempfile
import zipfile
import zlib
from pathlib import Path

DEFAULT_VERSION = "2026.2.3"
REPO_BASE = "https://www.jetbrains.com/intellij-repository/releases/com/jetbrains/intellij/idea"
ULTIMATE_JARS = (
    "lib/intellij.platform.dap.jar",
    "lib/eclipse.lsp4j.debug.jar",
    "lib/eclipse.lsp4j.jsonrpc.debug.jar",
)


def resolve_url(url: str) -> str:
    proc = subprocess.run(
        ["curl", "-fsSLI", "--retry", "3", "-o", "/dev/null", "-w", "%{url_effective}", url],
        stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    if proc.returncode != 0 or not proc.stdout.strip():
        raise RuntimeError("cannot resolve " + url + ": " + proc.stderr.strip())
    return proc.stdout.strip()


def http_range(url: str, start: int, end: int) -> bytes:
    proc = subprocess.run(
        ["curl", "-fsSL", "--retry", "3", "-r", f"{start}-{end}", url],
        stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if proc.returncode != 0:
        raise RuntimeError("range request failed: " + proc.stderr.decode("utf-8", "replace"))
    return proc.stdout


def remote_size(url: str) -> int:
    proc = subprocess.run(
        ["curl", "-fsSL", "--retry", "3", "-r", "0-0", "-D", "-", "-o", "/dev/null", url],
        stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    if proc.returncode != 0:
        raise RuntimeError("size request failed: " + proc.stderr.strip())
    matches = re.findall(r"(?im)^content-range:\s*bytes\s+\d+-\d+/(\d+)\s*$", proc.stdout)
    if matches:
        return int(matches[-1])
    raise RuntimeError("cannot determine remote zip size")


def central_entries(url: str):
    size = remote_size(url)
    tail_start = max(0, size - 262144)
    tail = http_range(url, tail_start, size - 1)
    eocd = tail.rfind(b"PK\x05\x06")
    if eocd < 0:
        raise RuntimeError("zip end-of-central-directory record missing")
    (_, _disk, _cd_disk, _disk_entries, _total_entries,
     cd_size, cd_offset, _comment_len) = struct.unpack_from("<4s4H2LH", tail, eocd)
    if cd_size == 0xFFFFFFFF or cd_offset == 0xFFFFFFFF:
        locator = tail.rfind(b"PK\x06\x07")
        if locator < 0:
            raise RuntimeError("zip64 locator missing")
        zip64_offset = struct.unpack_from("<Q", tail, locator + 8)[0]
        header = http_range(url, zip64_offset, zip64_offset + 55)
        (_, _record_size, _made, _needed, _disk, _cd_disk, _disk_entries,
         _total_entries, cd_size, cd_offset) = struct.unpack_from("<4sQ2H2L4Q", header, 0)
    directory = http_range(url, cd_offset, cd_offset + cd_size - 1)
    entries = {}
    offset = 0
    while offset + 46 <= len(directory) and directory[offset:offset + 4] == b"PK\x01\x02":
        (_, _made, _needed, _flags, method, _time, _date, _crc,
         compressed, uncompressed, name_len, extra_len, comment_len,
         _disk_start, _internal, _external, local_offset) = struct.unpack_from(
            "<4s6H3L5H2L", directory, offset)
        name = directory[offset + 46:offset + 46 + name_len].decode("utf-8", "replace")
        extra = directory[offset + 46 + name_len:offset + 46 + name_len + extra_len]
        if compressed == 0xFFFFFFFF or uncompressed == 0xFFFFFFFF or local_offset == 0xFFFFFFFF:
            cursor = 0
            while cursor + 4 <= len(extra):
                tag, length = struct.unpack_from("<HH", extra, cursor)
                payload = extra[cursor + 4:cursor + 4 + length]
                cursor += 4 + length
                if tag == 0x0001:
                    position = 0
                    if uncompressed == 0xFFFFFFFF and position + 8 <= len(payload):
                        uncompressed = struct.unpack_from("<Q", payload, position)[0]
                        position += 8
                    if compressed == 0xFFFFFFFF and position + 8 <= len(payload):
                        compressed = struct.unpack_from("<Q", payload, position)[0]
                        position += 8
                    if local_offset == 0xFFFFFFFF and position + 8 <= len(payload):
                        local_offset = struct.unpack_from("<Q", payload, position)[0]
                    break
        entries[name] = (method, compressed, uncompressed, local_offset)
        offset += 46 + name_len + extra_len + comment_len
    return entries


def fetch_remote_entry(url: str, name: str, destination: Path, entries=None) -> None:
    entries = entries or central_entries(url)
    if name not in entries:
        raise RuntimeError(f"{name} is missing from {url}")
    method, compressed, uncompressed, local_offset = entries[name]
    header = http_range(url, local_offset, local_offset + 29)
    if header[:4] != b"PK\x03\x04":
        raise RuntimeError(f"bad local header for {name}")
    name_len, extra_len = struct.unpack_from("<HH", header, 26)
    data_offset = local_offset + 30 + name_len + extra_len
    payload = http_range(url, data_offset, data_offset + compressed - 1)
    if method == 0:
        data = payload
    elif method == 8:
        data = zlib.decompress(payload, -zlib.MAX_WBITS)
    else:
        raise RuntimeError(f"unsupported compression method {method} for {name}")
    if len(data) != uncompressed:
        raise RuntimeError(f"size mismatch for {name}: {len(data)} vs {uncompressed}")
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_bytes(data)


def main() -> int:
    version = sys.argv[1] if len(sys.argv) >= 2 else DEFAULT_VERSION
    target = Path(sys.argv[2]) if len(sys.argv) >= 3 else Path("/opt") / f"ideaIC-{version}"
    target = target.expanduser()
    required_ultimate = [target / "lib" / Path(name).name for name in ULTIMATE_JARS]
    if (target / "lib").is_dir() and any((target / "lib").glob("*.jar")):
        if all(path.is_file() for path in required_ultimate):
            print(f"fetch-intellij-sdk: {target} already has IntelliJ libraries")
            return 0
    ic_url = f"{REPO_BASE}/ideaIC/{version}/ideaIC-{version}.zip"
    iu_url = f"{REPO_BASE}/ideaIU/{version}/ideaIU-{version}.zip"
    target.mkdir(parents=True, exist_ok=True)
    if not any((target / "lib").glob("*.jar")):
        with tempfile.TemporaryDirectory(prefix="rasta-idea-sdk-") as temp_name:
            archive = Path(temp_name) / "ideaIC.zip"
            print(f"fetch-intellij-sdk: downloading {ic_url}", flush=True)
            command = ["curl", "-fL", "--retry", "3", "--silent", "--show-error",
                       "-o", str(archive), ic_url]
            if subprocess.run(command).returncode != 0:
                print("fetch-intellij-sdk: download failed", file=sys.stderr)
                return 1
            print("fetch-intellij-sdk: extracting lib/", flush=True)
            with zipfile.ZipFile(archive) as zip_file:
                entries = zip_file.infolist()
                lib_prefix = None
                for info in entries:
                    name = info.filename
                    if name.startswith("lib/"):
                        lib_prefix = "lib/"
                        break
                    parts = name.split("/")
                    if len(parts) >= 2 and parts[1] == "lib":
                        lib_prefix = parts[0] + "/lib/"
                        break
                if lib_prefix is None:
                    print("fetch-intellij-sdk: archive did not contain lib/", file=sys.stderr)
                    return 1
                for info in entries:
                    if info.is_dir():
                        continue
                    name = info.filename
                    if name.startswith(lib_prefix):
                        relative = name[len(lib_prefix):]
                        destination = target / "lib" / relative
                        destination.parent.mkdir(parents=True, exist_ok=True)
                        with zip_file.open(info) as source, destination.open("wb") as sink:
                            shutil.copyfileobj(source, sink)
                    elif name == "build.txt" or name == lib_prefix[:-4] + "build.txt":
                        (target / "build.txt").write_bytes(zip_file.read(info))
    if not (target / "build.txt").is_file():
        (target / "build.txt").write_text(f"IU-{version}\n", encoding="utf-8")
    print("fetch-intellij-sdk: range-fetching Ultimate DAP jars", flush=True)
    iu_url = resolve_url(iu_url)
    entries = central_entries(iu_url)
    for name, destination in zip(ULTIMATE_JARS, required_ultimate):
        if not destination.is_file():
            fetch_remote_entry(iu_url, name, destination, entries)
    if not any((target / "lib").glob("*.jar")):
        print("fetch-intellij-sdk: extracted lib/ is empty", file=sys.stderr)
        return 1
    print(f"fetch-intellij-sdk: ready at {target}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
