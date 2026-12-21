#!/usr/bin/env python3
"""Build Rasta's native executables for the current platform with GraalVM.

GraalVM is selected from:
  1. GRAALVM_HOME (when it points at a GraalVM installation),
  2. the Java currently selected by rsdk,
  3. JAVA_HOME (when it points at a GraalVM installation),
  4. native-image on PATH.

Only the current operating system and architecture are built. The executables
are written to build/native/<os>-<arch>/bin/.
"""
from __future__ import annotations

import argparse
import os
import platform
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TOOLS = (
    ("rasta", "rasta-cli", "rasta.cli.RastaCli"),
    ("jah", "jah", "rasta.jah.Jah"),
    ("rasta-lsp", "rasta-lsp", "rasta.lsp.RastaLspServer"),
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


def native_image_in(home: Path) -> Path | None:
    bin_dir = home / "bin"
    names = (
        ("native-image.exe", "native-image.cmd", "native-image")
        if platform.system().lower() == "windows"
        else ("native-image",)
    )
    for name in names:
        candidate = bin_dir / name
        if candidate.is_file():
            return candidate
    return None


def is_graal_home(home: Path | None) -> bool:
    return home is not None and home.is_dir() and native_image_in(home) is not None


def rsdk_graal_home() -> tuple[Path | None, str]:
    rsdk_home = Path(os.environ.get("RSDK_HOME", Path.home() / ".rsdk"))
    rsdk_cmd = None
    for name in ("rsdk", "rsdk.exe"):
        for candidate in (rsdk_home / "bin" / name, rsdk_home / name):
            if candidate.is_file():
                rsdk_cmd = candidate
                break
        if rsdk_cmd is not None:
            break
    if rsdk_cmd is None:
        found = shutil.which("rsdk")
        if found:
            rsdk_cmd = Path(found)
    if rsdk_cmd is None:
        return None, "rsdk not found"
    try:
        proc = subprocess.run(
            [str(rsdk_cmd), "current", "java"],
            cwd=str(ROOT),
            text=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            timeout=30,
        )
    except (OSError, subprocess.TimeoutExpired) as error:
        return None, f"rsdk could not be run: {error}"
    output = (proc.stdout or proc.stderr).strip()
    if proc.returncode != 0 or not output:
        return None, f"rsdk current java failed: {output or 'no output'}"
    parts = output.split()
    selected = parts[-1] if parts else output
    if "graal" not in selected.lower():
        return None, f"rsdk current java is {output}, not GraalVM"
    tools_java = rsdk_home / "tools" / "java"
    for candidate in (tools_java / "current", tools_java / selected):
        if is_graal_home(candidate):
            return candidate.resolve(), output
    return None, f"rsdk selected {output}, but its GraalVM directory was not found"


def find_graalvm() -> tuple[Path, Path, str]:
    tries: list[tuple[str, Path | None]] = []
    env_home = os.environ.get("GRAALVM_HOME")
    if env_home:
        tries.append(("GRAALVM_HOME", Path(env_home).expanduser()))
    rsdk_home, rsdk_note = rsdk_graal_home()
    if rsdk_home is not None:
        tries.append(("rsdk", rsdk_home))
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        tries.append(("JAVA_HOME", Path(java_home).expanduser()))
    native_image = shutil.which("native-image") or shutil.which("native-image.cmd")
    if native_image:
        tries.append(("PATH", Path(native_image).resolve().parent.parent))

    for source, home in tries:
        if is_graal_home(home):
            assert home is not None
            native = native_image_in(home)
            assert native is not None
            return home.resolve(), native, source
    detail = f"rsdk: {rsdk_note}"
    raise SystemExit(
        "build-native: GraalVM with native-image was not found (" + detail + ").\n"
        "Install it with rsdk, for example:\n"
        "  rsdk install java 25.0.5.1-graal\n"
        "  rsdk default java 25.0.5.1-graal\n"
        "or set GRAALVM_HOME to an installed GraalVM."
    )


def find_maven() -> str:
    for name in ("mvn", "mvn.cmd", "mvn.bat"):
        found = shutil.which(name)
        if found:
            return found
    rsdk_home = Path(os.environ.get("RSDK_HOME", Path.home() / ".rsdk"))
    for name in ("mvn", "mvn.cmd"):
        candidate = rsdk_home / "tools" / "maven" / "current" / "bin" / name
        if candidate.is_file():
            return str(candidate)
    raise SystemExit("build-native: Maven (mvn) is required to prepare the build classpath.")


def wrap_batch(command: list[str]) -> list[str]:
    if os.name == "nt" and Path(command[0]).suffix.lower() in (".cmd", ".bat"):
        return ["cmd", "/c", *command]
    return command


def run(command: list[str], env: dict[str, str]) -> None:
    print("+ " + " ".join(command), flush=True)
    proc = subprocess.run(wrap_batch(command), cwd=str(ROOT), env=env)
    if proc.returncode != 0:
        raise SystemExit(f"build-native: command failed with exit code {proc.returncode}")


def env_path(env: dict[str, str], value: str) -> None:
    key = next((candidate for candidate in env if candidate.upper() == "PATH"), "PATH")
    env[key] = value


def argfile_line(value: str) -> str:
    if value == "" or any(character.isspace() for character in value) or '"' in value:
        return '"' + value.replace('"', '\\"') + '"'
    return value


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--skip-maven", action="store_true", help="Reuse existing classes and runtime-classpath.txt files")
    args = parser.parse_args()

    graal_home, native_image, source = find_graalvm()
    label = platform_label()
    output_dir = ROOT / "build" / "native" / label / "bin"
    output_dir.mkdir(parents=True, exist_ok=True)

    env = dict(os.environ)
    java_key = next((candidate for candidate in env if candidate.upper() == "JAVA_HOME"), "JAVA_HOME")
    env[java_key] = str(graal_home)
    path_key = next((candidate for candidate in env if candidate.upper() == "PATH"), "PATH")
    env_path(env, str(graal_home / "bin") + os.pathsep + env.get(path_key, ""))
    print(f"build-native: GraalVM from {source}: {graal_home}", flush=True)
    print(f"build-native: platform {label}", flush=True)

    if not args.skip_maven:
        maven = find_maven()
        run(
            [
                maven,
                "-B",
                "-ntp",
                "-DskipTests",
                "clean",
                "package",
                "dependency:build-classpath",
                "-DincludeScope=runtime",
                "-Dmdep.outputFile=target/runtime-classpath.txt",
            ],
            env,
        )

    suffix = exe_suffix()
    for tool, module_name, main_class in TOOLS:
        module = ROOT / module_name
        classes = module / "target" / "classes"
        classpath_file = module / "target" / "runtime-classpath.txt"
        if not classes.is_dir() or not classpath_file.is_file():
            raise SystemExit(
                f"build-native: missing build output for {tool}. Run without --skip-maven first."
            )
        entries = [str(classes)]
        for entry in classpath_file.read_text(encoding="utf-8").strip().split(os.pathsep):
            if not entry:
                continue
            normalized = entry.replace("\\", "/")
            # Native Image gets its optimizing Truffle runtime from GraalVM itself;
            # the hot-spot truffle-runtime/compiler jars are for JVM/JVMCI runs.
            if any(marker in normalized for marker in (
                    "/truffle-runtime/", "/truffle-compiler/", "/jniutils/")):
                continue
            entries.append(entry)
        classpath = os.pathsep.join(entries)
        if os.name == "nt":
            classpath = classpath.replace("\\", "/")
        output = output_dir / (tool + suffix)
        # native-image appends .exe on Windows when given a base name.
        native_output = output_dir / tool if os.name == "nt" else output
        if output.exists():
            output.unlink()
        if native_output != output and native_output.exists():
            native_output.unlink()
        args_file = output_dir / f".{tool}.args"
        output_arg = str(native_output)
        if os.name == "nt":
            output_arg = output_arg.replace("\\", "/")
        arguments = [
            "--no-fallback",
            "--initialize-at-build-time=rasta.lang.RastaLanguageProvider,rasta.lang.RastaPanicGen,rasta.lang.RastaPanicKeysGen,rasta.lang.RastaPanicLocalsGen,rasta.lang.RastaPanicFramesGen,rasta.lang.RastaPanicFrameViewGen,rasta.lang.RastaPanicGen$InteropLibraryExports,rasta.lang.RastaPanicGen$InteropLibraryExports$Uncached,rasta.lang.RastaPanicGen$InteropLibraryExports$Cached,rasta.lang.RastaExitGen$InteropLibraryExports,rasta.lang.RastaExitGen$InteropLibraryExports$Uncached,rasta.lang.RastaExitGen$InteropLibraryExports$Cached,rasta.lang.RastaPanicKeysGen$InteropLibraryExports,rasta.lang.RastaPanicKeysGen$InteropLibraryExports$Uncached,rasta.lang.RastaPanicKeysGen$InteropLibraryExports$Cached,rasta.lang.RastaPanicLocalsGen$InteropLibraryExports,rasta.lang.RastaPanicLocalsGen$InteropLibraryExports$Uncached,rasta.lang.RastaPanicLocalsGen$InteropLibraryExports$Cached,rasta.lang.RastaPanicFramesGen$InteropLibraryExports,rasta.lang.RastaPanicFramesGen$InteropLibraryExports$Uncached,rasta.lang.RastaPanicFramesGen$InteropLibraryExports$Cached,rasta.lang.RastaPanicFrameViewGen$InteropLibraryExports,rasta.lang.RastaPanicFrameViewGen$InteropLibraryExports$Uncached,rasta.lang.RastaPanicFrameViewGen$InteropLibraryExports$Cached",
            "-cp",
            classpath,
            "-o",
            output_arg,
            main_class,
        ]
        args_file.write_text("\n".join(argfile_line(argument) for argument in arguments) + "\n", encoding="utf-8")
        try:
            relative_args = args_file.relative_to(ROOT).as_posix()
            run([str(native_image), "@" + relative_args], env)
        finally:
            if args_file.exists():
                args_file.unlink()
        if not output.is_file():
            raise SystemExit(f"build-native: native-image did not create {output}")
        print(f"build-native: built {output}", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
