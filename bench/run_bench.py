#!/usr/bin/env python3
"""Benchmark Rasta against Java on compute and dread concurrency workloads.

Both sides run the same algorithm and workload size in fresh processes and print:
  BENCH_START
  COLD <nanoseconds>
  WARM <nanoseconds>
  RESULT <deterministic value>

The Rasta side runs on GraalVM with JVMCI enabled and the optimizing Truffle runtime.
Cold is the first timed invocation in a fresh process; warm is the best of three timed
passes after a 1 second warm-up. The runner verifies matching results, runs each side in
fresh processes, takes the best of `--tries` (default 4), and prints a Markdown report.
"""
from __future__ import annotations

import argparse
import os
import platform
import shutil
import subprocess
import sys
import tempfile
import time
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BENCH_DIR = ROOT / "bench"
RASTA_DIR = BENCH_DIR / "rasta"
JAVA_SOURCE = BENCH_DIR / "java" / "Bench.java"
JAVA_FLAGS = ["-XX:+UseJVMCICompiler"]
EXE_SUFFIX = ".exe" if os.name == "nt" else ""


@dataclass(frozen=True)
class Benchmark:
    name: str
    kind: str
    operation: str
    description: str
    result_size: str


BENCHMARKS = [
    Benchmark(
        "fib",
        "compute",
        "Integer recursion",
        "Recursive Fibonacci fib(32): arithmetic, branches, function calls.",
        "F(32)",
    ),
    Benchmark(
        "strings",
        "compute",
        "Text and allocation",
        "Recursive tree of concatenations at depth 20: Text allocation, copying, .len().",
        "sum of lengths",
    ),
    Benchmark(
        "closures",
        "compute",
        "Closures and higher-order calls",
        "Depth-22 recursion creating closure pairs per node and invoking them indirectly.",
        "tree value",
    ),
    Benchmark(
        "pattern",
        "compute",
        "Tagged unions and pattern matching",
        "Depth-20 union tree (Lit/Add) constructed then evaluated with match.",
        "expression value",
    ),
    Benchmark(
        "dread_spawn",
        "dread",
        "Dread spawn and join",
        "Depth-12 dread tree spawning 4096 virtual-thread leaves and joining every scope.",
        "leaf count",
    ),
    Benchmark(
        "dread_message",
        "dread",
        "Dread message passing",
        "Four producers and four consumers exchange 16000 queue messages (4000 each) through a dread scope.",
        "message sum",
    ),
    Benchmark(
        "dread_cluster",
        "dread",
        "Dread cluster mailboxes",
        "Four dread worker nodes route a message 16000 hops around a mailbox ring.",
        "routed value",
    ),
]


def run_command(command: list[str], cwd: Path, env: dict[str, str] | None = None) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        command,
        cwd=str(cwd),
        env=env,
        text=True,
        encoding="utf-8",
        errors="replace",
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )


def find_graalvm_java() -> tuple[Path, str]:
    candidates: list[tuple[str, Path]] = []
    explicit = os.environ.get("RASTA_BENCH_JAVA")
    if explicit:
        candidates.append(("RASTA_BENCH_JAVA", Path(explicit)))
    graal_home = os.environ.get("GRAALVM_HOME")
    if graal_home:
        candidates.append(("GRAALVM_HOME", Path(graal_home) / "bin" / f"java{EXE_SUFFIX}"))
    rsdk_home = Path(os.environ.get("RSDK_HOME", Path.home() / ".rsdk"))
    rsdk = None
    for name in ("rsdk", "rsdk.exe"):
        for candidate in (rsdk_home / "bin" / name, rsdk_home / name):
            if candidate.is_file():
                rsdk = candidate
                break
        if rsdk is not None:
            break
    if rsdk is not None:
        try:
            current = run_command([str(rsdk), "current", "java"], ROOT)
            selected = (current.stdout or current.stderr).strip()
            if current.returncode == 0 and "graal" in selected.lower():
                candidates.append(("rsdk", rsdk_home / "tools" / "java" / "current" / "bin" / f"java{EXE_SUFFIX}"))
        except OSError:
            pass
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidates.append(("JAVA_HOME", Path(java_home) / "bin" / f"java{EXE_SUFFIX}"))
    path_java = shutil.which("java")
    if path_java:
        candidates.append(("PATH", Path(path_java)))
    for source, java in candidates:
        if not java.is_file():
            continue
        proc = run_command([str(java), "-version"], ROOT)
        version_text = (proc.stderr or proc.stdout).strip()
        if proc.returncode == 0 and "GraalVM" in version_text:
            check = run_command([str(java), *JAVA_FLAGS, "-version"], ROOT)
            if check.returncode != 0:
                continue
            lines = version_text.splitlines()
            label = lines[0] if lines else "Oracle GraalVM"
            jvmci_line = next((line.strip() for line in lines if "JVMCI" in line), "")
            if jvmci_line:
                label += " / " + jvmci_line
            print(f"bench: using GraalVM ({source}): {java}", flush=True)
            return java.resolve(), label
    raise SystemExit(
        "bench: GraalVM with JVMCI was not found. Install it with rsdk:\n"
        "  rsdk install java 25.0.5.1-graal\n"
        "  rsdk default java 25.0.5.1-graal\n"
        "or set RASTA_BENCH_JAVA to a GraalVM java binary."
    )


def measure_process(command: list[str], label: str, env: dict[str, str] | None = None) -> tuple[int, int, int, float]:
    started = time.perf_counter()
    proc = subprocess.Popen(
        command,
        cwd=str(ROOT),
        env=env,
        text=True,
        encoding="utf-8",
        errors="replace",
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    try:
        marker = proc.stdout.readline()
        startup_ms = (time.perf_counter() - started) * 1000.0
        rest = proc.stdout.read()
        stderr = proc.stderr.read()
        code = proc.wait()
    finally:
        if proc.poll() is None:
            proc.kill()
            proc.wait()
    if marker.strip() != "BENCH_START":
        raise RuntimeError(
            f"{label} did not print BENCH_START marker (exit {code}):\n"
            f"stdout={marker}{rest}\nstderr={stderr.strip()}"
        )
    if code != 0:
        raise RuntimeError(f"{label} failed (exit {code}):\n{stderr.strip()}")
    values: dict[str, int] = {}
    for line in rest.splitlines():
        line = line.strip()
        if line.startswith("COLD "):
            values["cold"] = int(line[5:].strip())
        elif line.startswith("WARM "):
            values["warm"] = int(line[5:].strip())
        elif line.startswith("RESULT "):
            values["result"] = int(line[7:].strip())
    missing = [key for key in ("cold", "warm", "result") if key not in values]
    if missing:
        raise RuntimeError(f"{label} missing fields {missing}:\n{rest}")
    return values["result"], values["cold"], values["warm"], startup_ms


def format_ns(ns: int) -> str:
    if ns >= 1_000_000_000:
        return f"{ns / 1_000_000_000.0:.2f} s"
    return f"{ns / 1_000_000.0:.1f} ms"


def spread_percent(values: list[int]) -> float:
    if not values:
        return 0.0
    best = min(values)
    worst = max(values)
    return 0.0 if best == 0 else (worst - best) / best * 100.0


def ratio(numerator: int, denominator: int) -> str:
    if denominator <= 0:
        return "n/a"
    value = numerator / denominator
    return f"{value:.0f}x" if value >= 1.0 else f"{value:.1f}x"


def benchmark_tables(rows: list[dict], kind: str) -> list[str]:
    lines = []
    for row in rows:
        bench: Benchmark = row["bench"]
        if bench.kind != kind:
            continue
        lines.append(
            f"| `{bench.name}` | {bench.operation} | "
            f"{format_ns(row['rasta_cold_best'])} | {format_ns(row['rasta_warm_best'])} | "
            f"{format_ns(row['java_cold_best'])} | {format_ns(row['java_warm_best'])} | "
            f"{ratio(row['rasta_cold_best'], row['java_cold_best'])} | "
            f"{ratio(row['rasta_warm_best'], row['java_warm_best'])} |"
        )
    return lines


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tries", type=int, default=4, help="Fresh-process tries per side (default: 4)")
    parser.add_argument("--bench", action="append", choices=[b.name for b in BENCHMARKS],
                        help="Run only the named benchmark (repeatable)")
    parser.add_argument("--output", type=Path, help="Also write the Markdown report to this path")
    args = parser.parse_args()
    tries = max(1, args.tries)
    selected = [b for b in BENCHMARKS if not args.bench or b.name in args.bench]

    jah = ROOT / "bin" / "jah"
    if not jah.is_file():
        print("bench: missing bin/jah; build first with: mvn -q package", file=sys.stderr)
        return 1
    for jar in ("jah/target/jah.jar", "rasta-lang/target/rasta-lang.jar"):
        if not (ROOT / jar).is_file():
            print(f"bench: missing {jar}; build first with: mvn -q package", file=sys.stderr)
            return 1

    java, jdk = find_graalvm_java()
    javac = java.parent / f"javac{EXE_SUFFIX}"
    if not javac.is_file():
        javac = Path(shutil.which("javac") or "javac")
    graal_bin = str(java.parent)
    base_env = dict(os.environ)
    base_env["PATH"] = graal_bin + os.pathsep + base_env.get("PATH", "")
    base_env["JAVA"] = str(java)
    base_env["RASTA_USE_JVM"] = "1"
    base_env["RASTA_JAVA_OPTS"] = " ".join(JAVA_FLAGS)
    # Windows cannot execute the POSIX launcher. Mirror its JVM command directly.
    rasta_command_prefix = (
        [str(java), *JAVA_FLAGS, "--enable-native-access=ALL-UNNAMED",
         "--sun-misc-unsafe-memory-access=allow", "-jar", str(ROOT / "jah/target/jah.jar")]
        if os.name == "nt" else [str(jah)]
    )

    with tempfile.TemporaryDirectory(prefix="rasta-bench-") as temp_name:
        classes = Path(temp_name)
        compile_proc = run_command([str(javac), "-d", str(classes), str(JAVA_SOURCE)], ROOT, base_env)
        if compile_proc.returncode != 0:
            print("bench: javac failed:\n" + compile_proc.stderr, file=sys.stderr)
            return 1
        java_command_prefix = [str(java), *JAVA_FLAGS, "-cp", str(classes), "Bench"]

        rows = []
        for bench in selected:
            rasta_cold: list[int] = []
            rasta_warm: list[int] = []
            java_cold: list[int] = []
            java_warm: list[int] = []
            rasta_starts: list[int] = []
            java_starts: list[int] = []
            rasta_result = None
            java_result = None
            for attempt in range(tries):
                result, cold, warm, startup_ms = measure_process(
                    rasta_command_prefix + ["run", str(RASTA_DIR / f"{bench.name}.rasta")],
                    f"Rasta {bench.name} try {attempt + 1}",
                    base_env,
                )
                if rasta_result is None:
                    rasta_result = result
                elif rasta_result != result:
                    raise RuntimeError(f"Rasta {bench.name} result changed: {rasta_result} vs {result}")
                rasta_cold.append(cold)
                rasta_warm.append(warm)
                rasta_starts.append(startup_ms)

                result, cold, warm, startup_ms = measure_process(
                    java_command_prefix + [bench.name],
                    f"Java {bench.name} try {attempt + 1}",
                    base_env,
                )
                if java_result is None:
                    java_result = result
                elif java_result != result:
                    raise RuntimeError(f"Java {bench.name} result changed: {java_result} vs {result}")
                java_cold.append(cold)
                java_warm.append(warm)
                java_starts.append(startup_ms)

            if rasta_result != java_result:
                raise RuntimeError(
                    f"{bench.name} result mismatch: Rasta={rasta_result}, Java={java_result}"
                )

            rows.append(
                {
                    "bench": bench,
                    "result": rasta_result,
                    "rasta_cold_best": min(rasta_cold),
                    "rasta_warm_best": min(rasta_warm),
                    "java_cold_best": min(java_cold),
                    "java_warm_best": min(java_warm),
                    "rasta_cold_spread": spread_percent(rasta_cold),
                    "rasta_warm_spread": spread_percent(rasta_warm),
                    "java_cold_spread": spread_percent(java_cold),
                    "java_warm_spread": spread_percent(java_warm),
                    "rasta_start_best": min(rasta_starts),
                    "java_start_best": min(java_starts),
                }
            )
            print(
                f"bench: {bench.name}: result={rasta_result}; "
                f"Rasta cold={format_ns(min(rasta_cold))}, warm={format_ns(min(rasta_warm))}; "
                f"Java cold={format_ns(min(java_cold))}, warm={format_ns(min(java_warm))}",
                file=sys.stderr, flush=True,
            )

    cpu = platform.processor().strip()
    if not cpu and Path("/proc/cpuinfo").is_file():
        for line in Path("/proc/cpuinfo").read_text(encoding="utf-8", errors="replace").splitlines():
            if line.startswith("model name"):
                cpu = line.split(":", 1)[1].strip()
                break
    if not cpu:
        cpu = "unknown"
    lines = [
        "# Rasta vs Java benchmarks",
        "",
        f"- Date (UTC): {time.strftime('%Y-%m-%d %H:%M:%S', time.gmtime())}",
        f"- Platform: {platform.system()} {platform.machine()}",
        f"- CPU: {cpu}",
        f"- JVM: {jdk}",
        f"- JVMCI: enabled (`{' '.join(JAVA_FLAGS)}`)",
        f"- Timings: cold = first run in a fresh process; warm = best of 3 timed passes after 1 s warm-up; best of {tries} fresh-process tries; lower is better.",
        "",
        "## Compute benchmarks",
        "",
        "| Benchmark | Operation class | Rasta cold | Rasta warm | Java cold | Java warm | Cold Rasta/Java | Warm Rasta/Java |",
        "|---|---|---:|---:|---:|---:|---:|---:|",
    ]
    lines += benchmark_tables(rows, "compute")
    lines += [
        "",
        "## Dread concurrency benchmarks",
        "",
        "| Benchmark | Operation class | Rasta cold | Rasta warm | Java cold | Java warm | Cold Rasta/Java | Warm Rasta/Java |",
        "|---|---|---:|---:|---:|---:|---:|---:|",
    ]
    lines += benchmark_tables(rows, "dread")
    lines += [
        "",
        "## Repeatability",
        "",
        "Spread is `(max - min) / best` across the fresh-process tries for each side.",
        "",
        "| Benchmark | Rasta cold spread | Rasta warm spread | Java cold spread | Java warm spread |",
        "|---|---:|---:|---:|---:|",
    ]
    for row in rows:
        lines.append(
            f"| `{row['bench'].name}` | {row['rasta_cold_spread']:.1f}% | {row['rasta_warm_spread']:.1f}% | "
            f"{row['java_cold_spread']:.1f}% | {row['java_warm_spread']:.1f}% |"
        )
    lines += [
        "",
        "## Start latency",
        "",
        "Best of the fresh-process tries. Wall time from process launch until the `BENCH_START` marker is read at benchmark entry, before warm-up or compute. It covers the launcher, JVM launch, class loading, Truffle context setup, and script loading/parsing.",
        "",
        "| Benchmark | Rasta start | Java start |",
        "|---|---:|---:|",
    ]
    for row in rows:
        lines.append(
            f"| `{row['bench'].name}` | {row['rasta_start_best']:.0f} ms | {row['java_start_best']:.0f} ms |"
        )
    lines += [
        "",
        "## Workloads",
        "",
        "| Benchmark | Workload | Result |",
        "|---|---|---|",
    ]
    for row in rows:
        bench: Benchmark = row["bench"]
        lines.append(
            f"| `{bench.name}` | {bench.description} | {row['result']} ({bench.result_size}) |"
        )
    lines += [
        "",
        "## Methodology",
        "",
        "- Both languages run the same algorithm, sizes, and deterministic result checks.",
        "- Both sides run on GraalVM with JVMCI and `-XX:+UseJVMCICompiler`; Rasta resolves lexically to Truffle frame slots, uses direct call targets with an inline call cache, Truffle DSL specializations, and the optimizing `truffle-runtime` provider.",
        "- Rasta timing uses `System.nanoTime()` through Java FFI around the workload; cold is the first invocation in a fresh process before any warm-up. Warm-up runs for 1 second (capped at 500 runs), then three timed passes run and the best pass is reported. The harness takes the best of `--tries` fresh-process tries per side.",
        "- Java timing uses `System.nanoTime()` around the workload with the same cold/warm split: one cold invocation, 1 second of warm-up, then three timed passes using repeated loops long enough to measure steady state, reporting the best average per invocation. The harness takes the best of `--tries` fresh-process tries per side.",
        "- Start latency is runner wall time from launching the process to reading the first line (`BENCH_START`) printed at benchmark entry, before warm-up or compute.",
        "- Dread concurrency benchmarks use Rasta `dread`/`spawn` virtual threads with native `channel()` mailboxes and `atomic()` counters; Java uses virtual threads with the same queue/atomic workloads.",
    ]
    report = "\n".join(lines) + "\n"
    print(report, end="")
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(report, encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
