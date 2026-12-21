#!/bin/sh
# Cross-platform packaging lives in scripts/package_dist.rasta. Keep this POSIX shim
# for existing callers. Usage: scripts/package-dist.sh <version> [outdir]
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
exec "$ROOT/bin/rasta" "$ROOT/scripts/package_dist.rasta" "$@"
