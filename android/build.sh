#!/usr/bin/env bash
set -euo pipefail
sdk=$(realpath "${SDK:?Set SDK to the downloaded tool directory}")
mode=${1:-debug}
repo=${HYPREMOTE_REPO:-}
[[ -z $repo || $repo =~ ^[a-zA-Z0-9][a-zA-Z0-9-]{0,38}/[a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,99}$ ]] ||
    { echo "Expected HYPREMOTE_REPO=owner/repository" >&2; exit 1; }
case "$mode" in
  release)
    : "${HYPREMOTE_REPO:?Set owner/repository}" "${HYPREMOTE_KEYSTORE:?Set release keystore path}" "${HYPREMOTE_ALIAS:?Set signing alias}" "${HYPREMOTE_STORE_PASS:?Set keystore password}"
    key=$(realpath "$HYPREMOTE_KEYSTORE")
    [[ -s $key && ! $key -ef $sdk/debug.p12 && "$HYPREMOTE_ALIAS" != debug ]] ||
        { echo "A separate release key is required." >&2; exit 1; }
    export HYPREMOTE_KEY_PASS=${HYPREMOTE_KEY_PASS:-$HYPREMOTE_STORE_PASS}
    sign=(--ks "$key" --ks-key-alias "$HYPREMOTE_ALIAS" --ks-pass env:HYPREMOTE_STORE_PASS --key-pass env:HYPREMOTE_KEY_PASS)
    ;;
  debug)
    if [[ ! -f $sdk/debug.p12 ]]; then
        (umask 077; keytool -genkeypair -keystore "$sdk/debug.p12" -storepass android -alias debug -dname CN=hypremoteDebug -keyalg RSA -validity 3650)
    fi
    sign=(--ks "$sdk/debug.p12" --ks-pass pass:android)
    ;;
  *) echo 'Usage: bash android/build.sh [debug|release]' >&2; exit 1;;
esac
cd "$(dirname "$0")"
tools="$sdk/android-15"
platform="$sdk/android-35/android.jar"
build=$(mktemp -d)
trap 'rm -rf "$build"' EXIT
export LD_LIBRARY_PATH="$tools/lib64:${LD_LIBRARY_PATH:-}"
cp -r assets "$build/assets"
if [[ -n $repo ]]; then printf '%s\n' "$repo" > "$build/assets/updates.txt"; fi
"$tools/aapt2" compile --dir res -o "$build/res.zip"
"$tools/aapt2" link -A "$build/assets" -I "$platform" --manifest AndroidManifest.xml "$build/res.zip" -o "$build/app.apk"
java -cp "$sdk/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 1.8 -classpath "$platform:$sdk/kotlin-stdlib.jar:$sdk/zxing.jar" *.kt -d "$build/app.jar"
"$tools/d8" --min-api 26 --lib "$platform" --output "$build" "$build/app.jar" "$sdk/kotlin-stdlib.jar" "$sdk/zxing.jar"
jar uf "$build/app.apk" -C "$build" classes.dex
"$tools/zipalign" -f 4 "$build/app.apk" "$build/aligned.apk"
"$tools/apksigner" sign "${sign[@]}" --v4-signing-enabled false --out "$build/signed.apk" "$build/aligned.apk"
"$tools/apksigner" verify --verbose --print-certs "$build/signed.apk"
output=../hypremote.apk
if [[ $mode == release ]]; then mkdir -p ../dist; output=../dist/hypremote.apk; fi
install -m644 "$build/signed.apk" "$output"
