#!/usr/bin/env sh
set -eu

# POSIX-sh compatible release installer because the documented invocation is
# `curl -fsSL .../install.sh | sh`. Each release is installed into its own
# version directory below the rasta tool home (default ~/.rsdk/tools/rasta)
# so multiple versions can sit side by side. Reinstalling a version replaces
# that version's directory and leaves other versions untouched.

REPOSITORY="${RASTA_REPOSITORY:-fralalonde/rasta}"
RSDK_HOME="${RSDK_HOME:-$HOME/.rsdk}"
RASTA_HOME="${RASTA_HOME:-$RSDK_HOME/tools/rasta}"
LEGACY_ROOT="${RASTA_LEGACY_ROOT:-${XDG_DATA_HOME:-$HOME/.local/share}}"
VERSION="${RASTA_VERSION:-}"
ARCHIVE="${RASTA_ARCHIVE:-}"
MODIFY_SHELL=ask
ACTIVATE=yes
TARGET_SHELL=""

usage() {
  cat <<'EOF'
Usage: install.sh [--version VERSION] [--archive PATH] [--yes]
                  [--no-modify-shell] [--shell bash|zsh|fish|nushell]
                  [--no-activate]

Installs the latest Rasta release (or --version VERSION) for this platform.
Each version lives in its own directory under $RASTA_HOME (default
$RSDK_HOME/tools/rasta, so rsdk sees it alongside other toolchains).
Reinstalling an existing version replaces its files. `current` points at the
installed version unless --no-activate is given.

Environment: RASTA_VERSION, RASTA_DOWNLOAD_BASE_URL, RASTA_REPOSITORY,
RASTA_HOME, RSDK_HOME, RASTA_ARCHIVE.
EOF
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    --version)
      [ "$#" -ge 2 ] || { echo "--version needs a value" >&2; exit 2; }
      VERSION="$2"
      shift 2
      ;;
    --archive)
      [ "$#" -ge 2 ] || { echo "--archive needs a value" >&2; exit 2; }
      ARCHIVE="$2"
      shift 2
      ;;
    --yes|-y)
      MODIFY_SHELL=yes
      shift
      ;;
    --no-modify-shell)
      MODIFY_SHELL=no
      shift
      ;;
    --shell)
      [ "$#" -ge 2 ] || { echo "--shell needs a value" >&2; exit 2; }
      TARGET_SHELL="$2"
      shift 2
      ;;
    --no-activate)
      ACTIVATE=no
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      usage >&2
      exit 2
      ;;
  esac
done

platform=""
case "$(uname -s)" in
  Linux) platform_os=linux ;;
  Darwin) platform_os=macos ;;
  *)
    echo "Unsupported platform: $(uname -s). Use install.ps1 on Windows." >&2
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

if [ -z "$VERSION" ]; then
  [ -z "$ARCHIVE" ] || { echo "--archive requires --version (or RASTA_VERSION)" >&2; exit 2; }
  command -v curl >/dev/null 2>&1 || { echo "curl is required to download Rasta." >&2; exit 1; }
  VERSION="$(curl --fail --silent --show-error --location "https://api.github.com/repos/$REPOSITORY/releases/latest" \
    | tr -d '\r' \
    | sed -n 's/.*"tag_name"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' \
    | head -n1)"
  [ -n "$VERSION" ] || { echo "Unable to determine the latest Rasta version; pass --version VERSION." >&2; exit 1; }
fi

case "$VERSION" in
  v*) tag="$VERSION" ;;
  [0-9]*) tag="v$VERSION" ;;
  *) tag="$VERSION" ;;
esac
safe_tag="$(printf '%s' "$tag" | tr '/+' '--')"
asset="rasta-${safe_tag}-${platform}.zip"
archive_root="rasta-${safe_tag}-${platform}"

tmp="$(mktemp -d)"
cleanup() { rm -rf "$tmp"; }
trap cleanup EXIT

archive_file="$ARCHIVE"
if [ -z "$archive_file" ]; then
  command -v curl >/dev/null 2>&1 || { echo "curl is required to download Rasta." >&2; exit 1; }
  base="${RASTA_DOWNLOAD_BASE_URL:-https://github.com/$REPOSITORY/releases/download/$tag}"
  archive_file="$tmp/$asset"
  curl --fail --silent --show-error --location --retry 3 --output "$archive_file" "$base/$asset"
  sums_file="$tmp/SHA256SUMS"
  if curl --fail --silent --show-error --location --output "$sums_file" "$base/SHA256SUMS"; then
    expected="$(awk -v name="$asset" '$2 == name || $2 == "*" name { print tolower($1); exit }' "$sums_file")"
    if [ -n "$expected" ]; then
      if command -v sha256sum >/dev/null 2>&1; then
        actual="$(sha256sum "$archive_file" | awk '{ print tolower($1) }')"
      elif command -v shasum >/dev/null 2>&1; then
        actual="$(shasum -a 256 "$archive_file" | awk '{ print tolower($1) }')"
      elif command -v openssl >/dev/null 2>&1; then
        actual="$(openssl dgst -sha256 "$archive_file" | sed 's/.*= //' | tr 'A-F' 'a-f')"
      else
        actual=""
      fi
      if [ -n "$actual" ] && [ "$actual" != "$expected" ]; then
        echo "Checksum mismatch for $asset (expected $expected, got $actual)." >&2
        exit 1
      fi
    else
      printf 'Warning: no checksum entry for %s in SHA256SUMS.\n' "$asset" >&2
    fi
  fi
else
  [ -f "$archive_file" ] || { echo "Archive not found: $archive_file" >&2; exit 1; }
  # Resolve relative paths before staging.
  case "$archive_file" in
    /*) ;;
    *) archive_file="$(CDPATH= cd -- "$(dirname -- "$archive_file")" && pwd)/$(basename -- "$archive_file")" ;;
  esac
fi

unpack="$tmp/unpack"
mkdir -p "$unpack"
if command -v unzip >/dev/null 2>&1; then
  unzip -q "$archive_file" -d "$unpack"
elif command -v python3 >/dev/null 2>&1; then
  python3 -m zipfile -e "$archive_file" "$unpack"
else
  echo "unzip or python3 is required to extract the Rasta archive." >&2
  exit 1
fi

extracted="$unpack/$archive_root"
if [ ! -d "$extracted" ]; then
  echo "Release archive is missing $archive_root" >&2
  exit 1
fi
for required in bin/jah bin/rastac bin/rasta-lsp VERSION; do
  if [ ! -f "$extracted/$required" ]; then
    echo "Release archive is missing $archive_root/$required" >&2
    exit 1
  fi
done
chmod +x "$extracted"/bin/* 2>/dev/null || true

mkdir -p "$RASTA_HOME"
target="$RASTA_HOME/$tag"
# Reinstalling an existing version replaces its files; other versions stay.
if [ -e "$target" ] || [ -L "$target" ]; then
  rm -rf "$target"
fi
mv "$extracted" "$target"

set_symlink() {
  link_path="$1"
  link_target="$2"
  if [ -L "$link_path" ] || [ -e "$link_path" ]; then
    rm -rf "$link_path"
  fi
  ln -s "$link_target" "$link_path"
}

if [ "$ACTIVATE" = yes ]; then
  set_symlink "$RASTA_HOME/current" "$tag"
fi
if [ ! -e "$RASTA_HOME/current" ] && [ ! -L "$RASTA_HOME/current" ]; then
  set_symlink "$RASTA_HOME/current" "$tag"
fi
if [ ! -e "$RASTA_HOME/default" ] && [ ! -L "$RASTA_HOME/default" ]; then
  set_symlink "$RASTA_HOME/default" "$tag"
fi

# Keep the historical ~/.local/share/rasta-<version>-<platform> path pointing
# at the versioned install too, so existing profiles and path scanners see the
# same versions.
if [ -n "$LEGACY_ROOT" ]; then
  legacy_path="$LEGACY_ROOT/rasta-${safe_tag}-${platform}"
  if mkdir -p "$LEGACY_ROOT" 2>/dev/null; then
    if [ -L "$legacy_path" ] || [ -e "$legacy_path" ]; then
      rm -rf "$legacy_path" 2>/dev/null || true
    fi
    ln -s "$target" "$legacy_path" 2>/dev/null || true
  fi
fi

printf 'Installed Rasta %s to %s\n' "$tag" "$target"

# ── Shell configuration ────────────────────────────────────────────────────
current_bin="$RASTA_HOME/current/bin"
config_shells=""
for shell_config in "bash:$HOME/.bashrc" "zsh:$HOME/.zshrc" "fish:$HOME/.config/fish" "nushell:$HOME/.config/nushell/config.nu"; do
  shell_name=${shell_config%%:*}
  config_path=${shell_config#*:}
  if [ -e "$config_path" ]; then
    config_shells="$config_shells $shell_name"
  fi
done
SHELLS="$config_shells"
if command -v nu >/dev/null 2>&1; then
  case " $SHELLS " in
    *" nushell "*) ;;
    *) SHELLS="$SHELLS nushell" ;;
  esac
fi
if [ -z "$config_shells" ]; then
  parent_shell="$(ps -o comm= -p "$PPID" 2>/dev/null | sed -e 's/^-//' -e 's#.*/##')"
  case "$parent_shell" in
    bash|zsh|fish) SHELLS="$SHELLS $parent_shell" ;;
    nu|nushell) SHELLS="$SHELLS nushell" ;;
    *)
      shell_fallback="${SHELL:-bash}"
      SHELLS="$SHELLS ${shell_fallback##*/}"
      ;;
  esac
fi
if [ -n "$TARGET_SHELL" ]; then
  case "$TARGET_SHELL" in
    bash|zsh|fish|nushell) SHELLS=" $TARGET_SHELL" ;;
    *) printf 'Unknown --shell: %s\n' "$TARGET_SHELL" >&2; exit 2 ;;
  esac
fi

if [ "$MODIFY_SHELL" = ask ]; then
  if [ -t 1 ]; then
    shell_label="$(printf '%s' "$SHELLS" | sed -e 's/^ //' -e 's/ /, /g')"
    printf 'Configure Rasta PATH for %s now? [Y/n] ' "$shell_label" >&2
    reply=""
    if read -r reply < /dev/tty 2>/dev/null; then
      :
    else
      reply=n
    fi
    case "$reply" in
      n|N|no|NO) MODIFY_SHELL=no ;;
      *) MODIFY_SHELL=yes ;;
    esac
  else
    MODIFY_SHELL=no
    printf 'No terminal available; shell configuration was not modified.\n' >&2
  fi
fi

configure_posix() {
  shell_name="$1"
  if [ "$shell_name" = bash ]; then rc_file="$HOME/.bashrc"; else rc_file="$HOME/.zshrc"; fi
  touch "$rc_file"
  if grep -Fq '# >>> rasta initialize >>>' "$rc_file"; then
    printf 'Rasta initialization already present in %s; not modified.\n' "$rc_file"
  else
    cat >> "$rc_file" <<EOF
# >>> rasta initialize >>>
export PATH="$current_bin:\$PATH"
# <<< rasta initialize <<<
EOF
    printf 'Configured %s via %s.\n' "$shell_name" "$rc_file"
  fi
}

configure_fish() {
  fish_loader="$HOME/.config/fish/conf.d/rasta.fish"
  mkdir -p "$(dirname "$fish_loader")"
  if [ -f "$fish_loader" ] && grep -Fq '# >>> rasta initialize >>>' "$fish_loader"; then
    printf 'Rasta initialization already present in %s; not modified.\n' "$fish_loader"
  else
    cat > "$fish_loader" <<EOF
# >>> rasta initialize >>>
if not contains "$current_bin" \$PATH
    set -gx PATH "$current_bin" \$PATH
end
# <<< rasta initialize <<<
EOF
    printf 'Configured fish via %s.\n' "$fish_loader"
  fi
}

configure_nushell() {
  nu_config="$HOME/.config/nushell/config.nu"
  mkdir -p "$(dirname "$nu_config")"
  if [ -f "$nu_config" ] && grep -Fq '# >>> rasta initialize >>>' "$nu_config"; then
    printf 'Rasta initialization already present in %s; not modified.\n' "$nu_config"
  else
    touch "$nu_config"
    cat >> "$nu_config" <<EOF

# >>> rasta initialize >>>
\$env.PATH = (\$env.PATH | prepend "$current_bin")
# <<< rasta initialize <<<
EOF
    printf 'Configured nushell via %s.\n' "$nu_config"
  fi
}

if [ "$MODIFY_SHELL" = yes ]; then
  for shell_name in $SHELLS; do
    case "$shell_name" in
      fish) configure_fish ;;
      nushell) configure_nushell ;;
      bash|zsh) configure_posix "$shell_name" ;;
    esac
  done
  printf 'Activate in the current session: export PATH="%s:$PATH"\n' "$current_bin"
else
  printf 'Shell configuration not modified. Activate Rasta with:\n'
  printf '  export PATH="%s:$PATH"\n' "$current_bin"
  for shell_name in $SHELLS; do
    case "$shell_name" in
      fish)
        printf '  fish: set -gx PATH "%s" $PATH\n' "$current_bin"
        ;;
      nushell)
        printf '  nushell: $env.PATH = ($env.PATH | prepend "%s")\n' "$current_bin"
        ;;
    esac
  done
fi
