#!/bin/sh
# Package versioned Rasta release archives. Usage: scripts/package-dist.sh <version> [outdir]
set -eu

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
VERSION=${1:?usage: scripts/package-dist.sh <version> [outdir]}
OUT=${2:-dist}
case "$OUT" in
  /*) ;;
  *) OUT="$ROOT/$OUT" ;;
esac

SAFE_VERSION=$(printf '%s' "$VERSION" | sed 's#[/+]#-#g')
command -v zip >/dev/null 2>&1 || { echo "package-dist: zip is required" >&2; exit 1; }
command -v sha256sum >/dev/null 2>&1 || { echo "package-dist: sha256sum is required" >&2; exit 1; }

for jar in jah/target/jah.jar rastac/target/rastac.jar rasta-lsp/target/rasta-lsp.jar rasta-lang/target/rasta-lang.jar; do
  if [ ! -f "$ROOT/$jar" ]; then
    echo "package-dist: missing $jar. Run mvn package first." >&2
    exit 1
  fi
done

mkdir -p "$OUT"
STAGE=$(mktemp -d "$OUT/.stage.XXXXXX")
trap 'rm -rf "$STAGE"' EXIT

rm -f \
  "$OUT/rasta-$SAFE_VERSION.zip" \
  "$OUT/jah-$SAFE_VERSION.zip" \
  "$OUT/rastac-$SAFE_VERSION.zip" \
  "$OUT/rasta-lang-$SAFE_VERSION.zip" \
  "$OUT/rasta-lsp-$SAFE_VERSION.zip" \
  "$OUT/rasta-vscode-$SAFE_VERSION.zip"

make_zip() {
  name=$1
  (cd "$STAGE" && zip -qr "$OUT/$name-$SAFE_VERSION.zip" "$name-$SAFE_VERSION")
}

write_version() {
  printf '%s\n' "$VERSION" > "$1/VERSION"
}

# Full distribution for installation and updates of the complete toolchain.
NAME="rasta-$SAFE_VERSION"
FULL="$STAGE/$NAME"
mkdir -p "$FULL/bin" "$FULL/lib" "$FULL/doc" "$FULL/examples"
install -m 755 "$ROOT/bin/jah" "$ROOT/bin/rastac" "$FULL/bin/"
cp "$ROOT/jah/target/jah.jar" \
   "$ROOT/rastac/target/rastac.jar" \
   "$ROOT/rasta-lsp/target/rasta-lsp.jar" \
   "$ROOT/rasta-lang/target/rasta-lang.jar" \
   "$FULL/lib/"
cp "$ROOT/README.md" "$ROOT/Jahfile" "$FULL/"
cp "$ROOT"/doc/*.md "$FULL/doc/"
cp "$ROOT"/examples/*.rasta "$FULL/examples/"
write_version "$FULL"
make_zip "rasta"

# Standalone jah build tool (shaded jar includes language, LSP, and Maven bridge).
NAME="jah-$SAFE_VERSION"
JAH="$STAGE/$NAME"
mkdir -p "$JAH/bin" "$JAH/lib"
install -m 755 "$ROOT/bin/jah" "$JAH/bin/"
cp "$ROOT/jah/target/jah.jar" "$JAH/lib/"
cp "$ROOT/README.md" "$JAH/"
write_version "$JAH"
make_zip "jah"

# Standalone rastac compiler front-end.
NAME="rastac-$SAFE_VERSION"
RASTAC="$STAGE/$NAME"
mkdir -p "$RASTAC/bin" "$RASTAC/lib"
install -m 755 "$ROOT/bin/rastac" "$RASTAC/bin/"
cp "$ROOT/rastac/target/rastac.jar" "$RASTAC/lib/"
cp "$ROOT/README.md" "$RASTAC/"
write_version "$RASTAC"
make_zip "rastac"

# Language library component.
NAME="rasta-lang-$SAFE_VERSION"
LANG="$STAGE/$NAME"
mkdir -p "$LANG/lib"
cp "$ROOT/rasta-lang/target/rasta-lang.jar" "$LANG/lib/"
cp "$ROOT/README.md" "$LANG/"
write_version "$LANG"
make_zip "rasta-lang"

# LSP server component.
NAME="rasta-lsp-$SAFE_VERSION"
LSP="$STAGE/$NAME"
mkdir -p "$LSP/lib"
cp "$ROOT/rasta-lsp/target/rasta-lsp.jar" "$LSP/lib/"
cp "$ROOT/README.md" "$LSP/"
write_version "$LSP"
make_zip "rasta-lsp"

# VS Code extension component.
NAME="rasta-vscode-$SAFE_VERSION"
VSCODE="$STAGE/$NAME"
mkdir -p "$VSCODE/syntaxes"
cp "$ROOT/rasta-vscode/package.json" \
   "$ROOT/rasta-vscode/extension.js" \
   "$ROOT/rasta-vscode/language-configuration.json" \
   "$ROOT/rasta-vscode/README.md" \
   "$VSCODE/"
cp "$ROOT/rasta-vscode/syntaxes/rasta.tmLanguage.json" "$VSCODE/syntaxes/"
write_version "$VSCODE"
make_zip "rasta-vscode"

(cd "$OUT" && sha256sum \
  "rasta-$SAFE_VERSION.zip" \
  "jah-$SAFE_VERSION.zip" \
  "rastac-$SAFE_VERSION.zip" \
  "rasta-lang-$SAFE_VERSION.zip" \
  "rasta-lsp-$SAFE_VERSION.zip" \
  "rasta-vscode-$SAFE_VERSION.zip" > SHA256SUMS)

echo "Packaged Rasta $VERSION into $OUT"
ls -1 "$OUT"/*.zip "$OUT/SHA256SUMS"
