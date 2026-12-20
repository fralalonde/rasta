#!/usr/bin/env python3
"""Package the Rasta VS Code extension as a standard .vsix release asset.

Usage: scripts/package_vsix.py <version> [outdir]

Builds <outdir>/rasta-vscode-<version>.vsix from rasta-vscode/ with the release
version stamped into package.json and extension.vsixmanifest. The archive follows
the standard VSIX layout accepted by `code --install-extension`.
"""
from __future__ import annotations

import json
import re
import sys
import zipfile
from pathlib import Path
from xml.sax.saxutils import escape, quoteattr

ROOT = Path(__file__).resolve().parent.parent
EXT_DIR = ROOT / "rasta-vscode"
EXCLUDED_NAMES = {
    ".gitignore",
    ".git-versioned-pom.xml",
    ".vscodeignore",
    "pom.xml",
}

# VS Code extensionDependencies carries identifiers only. Record the pinned
# versions in the standard VSIX dependency elements as well.
DEPENDENCY_VERSIONS = {
    "kdl-org.kdl": "2.1.3",
}


def package_version(version: str) -> str:
    raw = version[1:] if version.startswith("v") else version
    if re.fullmatch(r"\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?", raw):
        return raw
    safe = re.sub(r"[^0-9A-Za-z.-]+", "-", raw).strip("-.") or "0.0.0"
    return f"0.0.0-snapshot.{safe}"


def vsix_filename(version: str) -> str:
    return f"rasta-vscode-{package_version(version).replace('+', '-')}.vsix"


def extension_files(version: str) -> dict[str, bytes]:
    package_path = EXT_DIR / "package.json"
    package_text = package_path.read_text(encoding="utf-8")
    package = json.loads(package_text)
    pkg_version = package_version(version)
    updated_package = re.sub(
        r'("version"\s*:\s*")[^"]*(")',
        lambda match: match.group(1) + pkg_version + match.group(2),
        package_text,
        count=1,
    )
    files: dict[str, bytes] = {}
    for path in sorted(EXT_DIR.rglob("*")):
        if not path.is_file():
            continue
        relative = path.relative_to(EXT_DIR).as_posix()
        if relative in EXCLUDED_NAMES or relative.startswith(("target/", ".git/", ".vscode/", "node_modules/")):
            continue
        if path.suffix == ".vsix":
            continue
        if relative == "README.md":
            relative = "readme.md"
            data = path.read_bytes()
        elif relative == "package.json":
            data = updated_package.encode("utf-8")
        else:
            data = path.read_bytes()
        files[f"extension/{relative}"] = data
    license_path = ROOT / "LICENSE"
    if license_path.is_file():
        files["extension/LICENSE"] = license_path.read_bytes()
    return files


def manifest_xml(package: dict, version: str) -> str:
    package_id = package["name"]
    display_name = package.get("displayName", package_id)
    description = package.get("description", "")
    categories = ", ".join(package.get("categories", []))
    engine = package.get("engines", {}).get("vscode", "*")
    repository = package.get("repository", {})
    repo_url = repository.get("url", "") if isinstance(repository, dict) else str(repository)
    tags = [package_id, display_name, f"__ext_{package_id}"]
    dependencies = list(package.get("extensionDependencies", []))
    dependency_entries = []
    for dependency in dependencies:
        dep_version = DEPENDENCY_VERSIONS.get(dependency)
        if dep_version:
            dependency_entries.append(
                f'\t\t<Dependency Id={quoteattr(dependency)} Version={quoteattr(dep_version)} />')
        else:
            dependency_entries.append(f'\t\t<Dependency Id={quoteattr(dependency)} />')
    if dependency_entries:
        dependencies_xml = "<Dependencies>\n" + "\n".join(dependency_entries) + "\n\t</Dependencies>"
    else:
        dependencies_xml = "<Dependencies />"
    properties = [
        ("Microsoft.VisualStudio.Code.Engine", engine),
        ("Microsoft.VisualStudio.Code.ExtensionDependencies", ",".join(dependencies)),
        ("Microsoft.VisualStudio.Code.ExtensionPack", ""),
        ("Microsoft.VisualStudio.Code.ExtensionKind", "workspace"),
        ("Microsoft.VisualStudio.Code.LocalizedLanguages", ""),
        ("Microsoft.VisualStudio.Code.EnabledApiProposals", ""),
        ("Microsoft.VisualStudio.Code.ExecutesCode", "true"),
    ]
    if repo_url:
        base = repo_url[:-4] if repo_url.endswith(".git") else repo_url
        properties += [
            ("Microsoft.VisualStudio.Services.Links.Source", repo_url),
            ("Microsoft.VisualStudio.Services.Links.Getstarted", repo_url),
            ("Microsoft.VisualStudio.Services.Links.GitHub", repo_url),
            ("Microsoft.VisualStudio.Services.Links.Support", base + "/issues"),
            ("Microsoft.VisualStudio.Services.Links.Learn", base + "#readme"),
        ]
    properties += [
        ("Microsoft.VisualStudio.Services.GitHubFlavoredMarkdown", "true"),
        ("Microsoft.VisualStudio.Services.Content.Pricing", "Free"),
    ]
    property_lines = "\n".join(
        f"\t\t\t\t<Property Id={quoteattr(key)} Value={quoteattr(value)} />"
        for key, value in properties
    )
    return f'''<?xml version="1.0" encoding="utf-8"?>
<PackageManifest Version="2.0.0" xmlns="http://schemas.microsoft.com/developer/vsx-schema/2011" xmlns:d="http://schemas.microsoft.com/developer/vsx-schema-design/2011">
\t<Metadata>
\t\t<Identity Language="en-US" Id={quoteattr(package_id)} Version={quoteattr(package_version(version))} Publisher={quoteattr(package["publisher"])} />
\t\t<DisplayName>{escape(display_name)}</DisplayName>
\t\t<Description xml:space="preserve">{escape(description)}</Description>
\t\t<Tags>{escape(",".join(tags))}</Tags>
\t\t<Categories>{escape(categories)}</Categories>
\t\t<GalleryFlags>Public</GalleryFlags>
\t\t<Properties>
{property_lines}
\t\t</Properties>
\t</Metadata>
\t<Installation>
\t\t<InstallationTarget Id="Microsoft.VisualStudio.Code" />
\t</Installation>
\t{dependencies_xml}
\t<Assets>
\t\t<Asset Type="Microsoft.VisualStudio.Code.Manifest" Path="extension/package.json" Addressable="true" />
\t\t<Asset Type="Microsoft.VisualStudio.Services.Content.Details" Path="extension/readme.md" Addressable="true" />
\t</Assets>
</PackageManifest>
'''


CONTENT_TYPES = '''<?xml version="1.0" encoding="utf-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension=".js" ContentType="application/javascript"/><Default Extension=".json" ContentType="application/json"/><Default Extension=".md" ContentType="text/markdown"/><Default Extension=".vsixmanifest" ContentType="text/xml"/></Types>
'''


def write_entry(archive: zipfile.ZipFile, name: str, data: bytes) -> None:
    info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
    info.compress_type = zipfile.ZIP_DEFLATED
    info.external_attr = 0o644 << 16
    archive.writestr(info, data)


def build_vsix(version: str, outdir: Path) -> Path:
    outdir = Path(outdir)
    outdir.mkdir(parents=True, exist_ok=True)
    output = outdir / vsix_filename(version)
    package = json.loads((EXT_DIR / "package.json").read_text(encoding="utf-8"))
    files = extension_files(version)
    with zipfile.ZipFile(output, "w") as archive:
        write_entry(archive, "extension.vsixmanifest", manifest_xml(package, version).encode("utf-8"))
        write_entry(archive, "[Content_Types].xml", CONTENT_TYPES.encode("utf-8"))
        for name, data in files.items():
            write_entry(archive, name, data)
    return output


def main() -> int:
    if len(sys.argv) < 2 or len(sys.argv) > 3 or sys.argv[1] in ("-h", "--help"):
        print("usage: scripts/package_vsix.py <version> [outdir]", file=sys.stderr)
        return 0 if len(sys.argv) == 2 and sys.argv[1] in ("-h", "--help") else 2
    version = sys.argv[1]
    outdir = Path(sys.argv[2]) if len(sys.argv) == 3 else ROOT / "dist"
    if not outdir.is_absolute():
        outdir = ROOT / outdir
    output = build_vsix(version, outdir)
    print(output)
    return 0


if __name__ == "__main__":
    sys.exit(main())
