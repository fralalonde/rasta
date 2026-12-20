#!/usr/bin/env sh
set -eu
ROOT="$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
PLUGIN_DIR="${ASDF_DATA_DIR:-$HOME/.asdf}/plugins/rasta"
mkdir -p "$PLUGIN_DIR"
cp -R "$ROOT/asdf-rasta"/. "$PLUGIN_DIR"/
chmod +x "$PLUGIN_DIR"/bin/*
printf 'Installed Rasta asdf plugin at %s\n' "$PLUGIN_DIR"
