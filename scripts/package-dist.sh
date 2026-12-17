#!/bin/sh
# Cross-platform packaging lives in scripts/package_dist.py. Keep this POSIX shim
# for existing callers. Usage: scripts/package-dist.sh <version> [outdir]
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
if command -v python3 >/dev/null 2>&1; then
  exec python3 "$ROOT/scripts/package_dist.py" "$@"
fi
exec python "$ROOT/scripts/package_dist.py" "$@"
