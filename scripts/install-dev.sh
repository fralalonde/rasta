#!/usr/bin/env sh
set -eu

# Build the working tree and deploy it as the dedicated `dev` version beside
# regularly installed releases. Run from the repository root:
#   ./scripts/install-dev.sh [--skip-build] [--no-activate]
#
# The deploy uses the same versioned layout as release installs:
#   ${RASTA_HOME:-$HOME/.rasta}/dev
# alongside tagged releases.

ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
DEV_VERSION="${RASTA_DEV_VERSION:-dev}"
SKIP_BUILD=no
INSTALL_ARGS=""
RASTA="$ROOT/bin/rasta"

JAVA_BIN="${JAVA:-java}"
if ! command -v "$JAVA_BIN" >/dev/null 2>&1; then
  echo "install-dev: no acceptable JDK found on PATH." >&2
  echo "Install JDK 25 or newer and make sure java is on PATH." >&2
  exit 1
fi
if ! JAVA_VERSION_OUTPUT="$("$JAVA_BIN" -version 2>&1)"; then
  echo "install-dev: could not run Java from '$JAVA_BIN'." >&2
  exit 1
fi
case "$JAVA_VERSION_OUTPUT" in
  *'"'*'"'*) ;;
  *) echo "install-dev: could not determine the Java version from '$JAVA_BIN -version'." >&2; exit 1 ;;
esac
JAVA_VERSION_TAIL="${JAVA_VERSION_OUTPUT#*\"}"
JAVA_VERSION="${JAVA_VERSION_TAIL%%\"*}"
case "$JAVA_VERSION" in
  1.*) JAVA_MAJOR="${JAVA_VERSION#1.}"; JAVA_MAJOR="${JAVA_MAJOR%%.*}" ;;
  *) JAVA_MAJOR="${JAVA_VERSION%%[!0-9]*}" ;;
esac
case "$JAVA_MAJOR" in
  ''|*[!0-9]*) echo "install-dev: could not determine the Java version from '$JAVA_BIN -version'." >&2; exit 1 ;;
esac
if [ "$JAVA_MAJOR" -lt 25 ]; then
  echo "install-dev: JDK 25 or newer is required on PATH (found Java $JAVA_VERSION at $JAVA_BIN)." >&2
  exit 1
fi

while [ "$#" -gt 0 ]; do
  case "$1" in
    --skip-build) SKIP_BUILD=yes; shift ;;
    --no-activate) INSTALL_ARGS="$INSTALL_ARGS --no-activate"; shift ;;
    -h|--help)
      cat <<'EOF'
Usage: scripts/install-dev.sh [--skip-build] [--no-activate]

Builds native Rasta executables from this git checkout and deploys them into
the dedicated `dev` version directory next to regular release installs under
${RASTA_HOME:-$HOME/.rasta}/dev.

--skip-build   reuse existing Maven/native build artifacts
--no-activate  keep the current symlink on its existing version
EOF
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      exit 2
      ;;
  esac
done

case "$(uname -s)" in
  Linux) platform_os=linux ;;
  Darwin) platform_os=macos ;;
  *)
    echo "Unsupported platform: $(uname -s). Use scripts/package_dist.rasta on your host." >&2
    exit 1
    ;;
esac
case "$(uname -m)" in
  x86_64|amd64) platform_arch=x86_64 ;;
  arm64|aarch64) platform_arch=arm64 ;;
  *)
    echo "Unsupported architecture: $(uname -m)" >&2
    exit 1
    ;;
esac
platform="${platform_os}-${platform_arch}"

cd "$ROOT"

if [ "$SKIP_BUILD" != yes ]; then
  if [ ! -f "$ROOT/rasta-cli/target/rasta.jar" ] && [ ! -x "$ROOT/build/native/${platform}/bin/rasta" ]; then
    if ! command -v mvn >/dev/null 2>&1; then
      echo "install-dev: Maven (mvn) was not found on PATH." >&2
      echo "Install Maven 3.9 or newer and make sure mvn is on PATH." >&2
      exit 1
    fi
    mvn -B -ntp -DskipTests package
  fi
  printf 'Building native Rasta for local development...\n'
  "$RASTA" "$ROOT/scripts/build_native.rasta"
fi

tmp="$(mktemp -d)"
cleanup() { rm -rf "$tmp"; }
trap cleanup EXIT HUP INT TERM

printf 'Packaging local development release %s...\n' "$DEV_VERSION"
"$RASTA" "$ROOT/scripts/package_dist.rasta" "$DEV_VERSION" "$tmp" >/dev/null

safe_version="$(printf '%s' "$DEV_VERSION" | tr '/+' '--')"
archive="$tmp/rasta-${safe_version}-${platform}.zip"
if [ ! -f "$archive" ]; then
  echo "Packaging did not produce $archive" >&2
  exit 1
fi

# Reuse the release installer's versioned layout, overwrite behavior, symlinks,
# and legacy-path registration for the dedicated dev directory.
# shellcheck disable=SC2086
sh "$ROOT/scripts/install.sh" --version "$DEV_VERSION" --archive "$archive" --no-modify-shell $INSTALL_ARGS

printf 'Local development release %s is ready under %s.\n' "$DEV_VERSION" \
  "${RASTA_HOME:-$HOME/.rasta}/$DEV_VERSION"
