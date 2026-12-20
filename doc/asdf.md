# asdf plugin

[asdf](https://asdf-vm.com/) manages Rasta versions through the `asdf-rasta/` plugin in
this repository. The plugin resolves GitHub release versions, verifies `SHA256SUMS` when
present, and extracts the official platform archive into the standard asdf install layout.

## Install the plugin

From a checkout of this repository:

```sh
sh scripts/install_asdf_plugin.sh
```

Or install the packaged plugin from the latest release:

```sh
mkdir -p "${ASDF_DATA_DIR:-$HOME/.asdf}/plugins/rasta"
unzip asdf-rasta-<X.Y.Z>.zip -d "${ASDF_DATA_DIR:-$HOME/.asdf}/plugins/rasta"
```

Release assets attach `asdf-rasta-<X.Y.Z>.zip`; each platform archive also contains the
plugin tree under `asdf-rasta/`.

## Use

```sh
asdf list all rasta
asdf install rasta latest
asdf install rasta X.Y.Z
asdf global rasta X.Y.Z
asdf current rasta
```

`asdf list all rasta` prints the published release versions in ascending order.
`asdf install rasta latest` selects the newest stable release; `latest-stable` also
accepts an optional prefix such as `0.0` to limit the choice. Installed binaries live
under `$ASDF_DATA_DIR/installs/rasta/<version>/bin`, and asdf shims expose `rasta`, `jah`,
`rastac`, and `rasta-lsp`.

The plugin downloads `rasta-v<version>-<os>-<arch>.zip` from the official GitHub release.
Set `RASTA_DOWNLOAD_BASE_URL` to download from a mirror or a local test server. More
packaging detail lives in [asdf-rasta/README.md](../asdf-rasta/README.md).
