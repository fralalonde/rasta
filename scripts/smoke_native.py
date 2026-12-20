#!/usr/bin/env python3
"""Smoke-test the native Rasta executables for the current platform."""
from __future__ import annotations

import json
import platform
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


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


def run(command: list[str], cwd: Path = ROOT, input_text: str | None = None) -> str:
    proc = subprocess.run(
        command,
        cwd=str(cwd),
        text=True,
        input=input_text,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        timeout=120,
    )
    if proc.returncode != 0:
        raise SystemExit(
            "smoke-native: command failed (" + str(proc.returncode) + "): " + " ".join(command) +
            "\n" + (proc.stderr.strip() or proc.stdout.strip())
        )
    return proc.stdout


def lsp_roundtrip(binary: Path) -> None:
    proc = subprocess.Popen(
        [str(binary)],
        cwd=str(ROOT),
        text=True,
        stdin=subprocess.PIPE,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    try:
        assert proc.stdin is not None and proc.stdout is not None

        def send(message: dict) -> None:
            body = json.dumps(message)
            proc.stdin.write(f"Content-Length: {len(body.encode('utf-8'))}\r\n\r\n{body}")
            proc.stdin.flush()

        def receive(request_id: int) -> dict:
            while True:
                headers: dict[str, str] = {}
                while True:
                    line = proc.stdout.readline()
                    if line in ("\r\n", "\n", ""):
                        break
                    key, value = line.split(":", 1)
                    headers[key.strip().lower()] = value.strip()
                length = int(headers["content-length"])
                payload = json.loads(proc.stdout.read(length))
                if payload.get("id") == request_id:
                    return payload

        send({"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {}})
        initialized = receive(1)
        info = initialized.get("result", {}).get("serverInfo", {})
        if info.get("name") != "rasta-lsp":
            raise SystemExit(f"smoke-native: unexpected LSP initialize response: {initialized}")
        send({"jsonrpc": "2.0", "id": 2, "method": "shutdown", "params": {}})
        receive(2)
        send({"jsonrpc": "2.0", "method": "exit", "params": {}})
        proc.stdin.close()
        if proc.wait(timeout=15) != 0:
            raise SystemExit("smoke-native: rasta-lsp exited nonzero")
    finally:
        if proc.poll() is None:
            proc.kill()
            proc.wait()
        stderr = proc.stderr.read() if proc.stderr else ""
        if stderr.strip():
            print(stderr.strip(), file=sys.stderr)


def main() -> int:
    label = platform_label()
    suffix = exe_suffix()
    bin_dir = ROOT / "build" / "native" / label / "bin"
    rasta = bin_dir / ("rasta" + suffix)
    jah = bin_dir / ("jah" + suffix)
    rastac = bin_dir / ("rastac" + suffix)
    lsp = bin_dir / ("rasta-lsp" + suffix)
    for binary in (rasta, jah, rastac, lsp):
        if not binary.is_file():
            raise SystemExit(f"smoke-native: missing {binary}; run scripts/build_native.py first")

    if not run([str(rasta), "version"]).startswith("rasta "):
        raise SystemExit("smoke-native: rasta version failed")
    direct_hello = run([str(rasta), str(ROOT / "examples" / "hello.rasta")]).strip()
    if direct_hello != "One love from Rasta":
        raise SystemExit(f"smoke-native: unexpected rasta output: {direct_hello!r}")
    if run([str(rasta), "check", str(ROOT / "examples" / "hello.rasta")]).strip() != "irie: hello.rasta":
        raise SystemExit("smoke-native: rasta check failed")
    if run([str(rasta), "eval", "print(6 * 7)"]).strip() != "42":
        raise SystemExit("smoke-native: rasta eval failed")
    if not run([str(jah), "version"]).startswith("jah "):
        raise SystemExit("smoke-native: jah version failed")
    if not run([str(rastac), "version"]).startswith("rastac "):
        raise SystemExit("smoke-native: rastac version failed")
    hello = run([str(jah), "run", str(ROOT / "examples" / "hello.rasta")]).strip()
    if hello != "One love from Rasta":
        raise SystemExit(f"smoke-native: unexpected hello output: {hello!r}")
    java_demo = run([str(jah), "run", str(ROOT / "examples" / "java.rasta")])
    if "foreign reflection = foreign" not in java_demo:
        raise SystemExit(f"smoke-native: unexpected Java FFI output: {java_demo!r}")
    stdlib_demo = run([str(jah), "run", str(ROOT / "examples" / "stdlib.rasta")])
    if "stdlib ok" not in stdlib_demo:
        raise SystemExit(f"smoke-native: unexpected stdlib output: {stdlib_demo!r}")
    for example in sorted((ROOT / "examples" / "stdlib").glob("*.rasta")):
        run([str(jah), "run", str(example)])
    rust_example = ROOT / "examples" / "rust-ffi.rasta"
    rust_release = ROOT / "examples" / "rust-ffi" / "native" / "target" / "release"
    if rust_example.is_file() and rust_release.is_dir() and any(
            path.suffix in (".so", ".dylib", ".dll") for path in rust_release.iterdir() if path.is_file()):
        rust_demo = run([str(jah), "run", str(rust_example)])
        if "add = 42" not in rust_demo or "One love, Rasta" not in rust_demo:
            raise SystemExit(f"smoke-native: unexpected Rust FFI output: {rust_demo!r}")
        if "recovered = divide by zero" not in rust_demo:
            raise SystemExit(f"smoke-native: Rust Err mapping missing: {rust_demo!r}")
    checked = run([str(rastac), "check", str(ROOT / "examples" / "hello.rasta")]).strip()
    if checked != "irie: hello.rasta":
        raise SystemExit(f"smoke-native: unexpected rastac check output: {checked!r}")
    lsp_roundtrip(lsp)
    with tempfile.TemporaryDirectory(prefix="rasta-native-smoke-") as temp_name:
        work = Path(temp_name)
        app = work / "smoke-app"
        run([str(jah), "new", "smoke-app"], cwd=work)
        output = run([str(rasta)], cwd=app).strip()
        if output != "One love from smoke-app":
            raise SystemExit(f"smoke-native: unexpected new-app output: {output!r}")
        build = run([str(jah), "build", "validate"], cwd=app)
        if "BUILD SUCCESS" not in build:
            raise SystemExit(f"smoke-native: embedded Maven output missing BUILD SUCCESS: {build!r}")

        probe = work / "fs_probe.rasta"
        probe_data = (work / "probe.txt").as_posix()
        probe.write_text(
            "use std.fs.{ writeText, appendText, readText, delete };\n"
            "use std.test.assertEqual;\n"
            "fn main() {\n"
            f"    let path = \"{probe_data}\";\n"
            "    writeText(path, \"one\")!;\n"
            "    appendText(path, \" love\")!;\n"
            "    assertEqual(readText(path)!, \"one love\", \"fs\");\n"
            "    print(delete(path));\n"
            "}\n",
            encoding="utf-8",
        )
        fs_demo = run([str(jah), "run", str(probe)], cwd=work).strip()
        if fs_demo != "true" or (work / "probe.txt").exists():
            raise SystemExit(f"smoke-native: unexpected fs output: {fs_demo!r}")
    print(f"smoke-native: {label} ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
