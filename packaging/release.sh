#!/usr/bin/env bash
# Builds local assets only. Does not publish or create a tag.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${HYPREMOTE_REPO:?Set owner/repository}" "${HYPREMOTE_KEYSTORE:?Set release keystore path}" "${HYPREMOTE_ALIAS:?Set signing alias}" "${HYPREMOTE_STORE_PASS:?Set keystore password}"
export SDK=$(realpath "${SDK:?Set SDK}")
version=$(sed -n 's/^version = "\(.*\)"/\1/p' desktop/Cargo.toml)
grep -Fq "android:versionName=\"$version\"" android/AndroidManifest.xml
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$PWD/desktop/target}"
(
    unset HYPREMOTE_STORE_PASS HYPREMOTE_KEY_PASS
    cargo test --release --locked --manifest-path desktop/Cargo.toml
    cargo build --release --locked --manifest-path desktop/Cargo.toml
    install -m755 "$CARGO_TARGET_DIR/release/hypremote" hypremote.new
    mv -f hypremote.new hypremote
    bash tests/run.sh
    bash packaging/linux.sh
)
bash android/build.sh release
cd dist
[[ "$(unzip -p hypremote.apk assets/updates.txt)" == "$HYPREMOTE_REPO" ]]
sha256sum "hypremote-$version-linux-x86_64.tar.gz" hypremote.apk > SHA256SUMS
sha256sum -c SHA256SUMS
