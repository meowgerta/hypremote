#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
java -cp "$SDK/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$SDK/kotlin-stdlib.jar" android/Shapes.kt tests/ExportShapes.kt -d "$tmp/shapes.jar"
java -cp "$SDK/kotlin-stdlib.jar:$tmp/shapes.jar" ExportShapesKt desktop/src/shapes.bin
