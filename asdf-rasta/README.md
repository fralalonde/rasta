# asdf plugin for Rasta

This asdf plugin installs official Rasta release archives into the standard asdf
layout. It resolves all GitHub release versions, supports optional prefix queries in
`latest-stable`, verifies `SHA256SUMS` when published, and extracts the platform zip.

## Install the plugin

From a checkout:

```sh
sh scripts/install_asdf_plugin.sh
```

Or install the `asdf-rasta-<version>.zip` asset from the latest release directly:

```sh
mkdir -p "${ASDF_DATA_DIR:-$HOME/.asdf}/plugins/rasta"
unzip asdf-rasta-<version>.zip -d "${ASDF_DATA_DIR:-$HOME/.asdf}/plugins/rasta"
```

Complete plugin documentation lives in [doc/asdf.md](../doc/asdf.md).

## Use

```sh
asdf plugin list
asdf list all rasta
asdf install rasta latest
asdf install rasta 0.0.7
asdf global rasta 0.0.7
asdf current rasta
```

Installed binaries live under `$ASDF_DATA_DIR/installs/rasta/<version>/bin`, and asdf
shims expose `jah`, `rastac`, and `rasta-lsp`. The plugin downloads
`rasta-v<version>-<os>-<arch>.zip` from the official GitHub release and supports
`RASTA_DOWNLOAD_BASE_URL` for mirrors and local tests.

## License

Rasta is distributed under the GNU General Public License v3.0 or later. See the
repository's [LICENSE](../LICENSE).
