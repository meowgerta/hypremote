#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
[[ $(uname -m) == x86_64 ]] || { echo 'Expected x86_64 Linux' >&2; exit 1; }
version=$(sed -n 's/^version = "\(.*\)"/\1/p' desktop/Cargo.toml)
[[ -n $version && $(./hypremote --version) == "hypremote $version" ]]
desktop-file-validate packaging/hypremote.desktop
pkg="hypremote-$version-linux-x86_64"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/$pkg" dist
cp --parents hypremote install.sh packaging/hypremote.desktop desktop/icons/{LICENSE,hypremote.svg} packaging/INSTALL.md CHANGELOG.md "$tmp/$pkg/"
chmod 755 "$tmp/$pkg/install.sh"
if [[ -f LICENSE ]]; then cp LICENSE "$tmp/$pkg/"; fi
python3 packaging/notices.py > "$tmp/$pkg/THIRD_PARTY.txt"
tar --sort=name --owner=0 --group=0 --numeric-owner -C "$tmp" -czf "dist/$pkg.tar.gz" "$pkg"
echo "dist/$pkg.tar.gz"
