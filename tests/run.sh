#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
java -cp "$SDK/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$SDK/kotlin-stdlib.jar" android/UpdatePolicy.kt tests/UpdateChecks.kt android/Link.kt android/PointerMotion.kt android/Shapes.kt tests/ExportShapes.kt tests/ShapesTest.kt tests/Motion.kt tests/Test.kt -d "$tmp/test.jar"
java -cp "$SDK/kotlin-stdlib.jar:$tmp/test.jar" ExportShapesKt desktop/src/shapes.bin --check
./hypremote --test > "$tmp/log" 2>&1 &
pid=$!
trap 'kill "$pid" || true; rm -rf "$tmp"' EXIT
sleep .5
kill -0 "$pid"
java -cp "$SDK/kotlin-stdlib.jar:$tmp/test.jar" TestKt "$(head -1 "$tmp/log")"
grep -F 'test: "T Привет"' "$tmp/log"
grep -F 'test: "S -4"' "$tmp/log"
grep -F 'test: "K 0 enter"' "$tmp/log"
grep -F 'test: "K 5 z"' "$tmp/log"
grep -F 'test: "K 0 f12"' "$tmp/log"
echo 'OK'
awk -F'[" ]' '/^test: "M / {x+=$4;y+=$5} END{print "Total movement",x,y; if (x!=554 || y!=-552) exit 1}' "$tmp/log"
awk -F'[" ]' '/^test: "M / {x+=$4;y+=$5} /^test: "L"/ {if (x!=580 || y!=-565)exit 1;clicked=1} /^test: "R"/ {if(x!=550 || y!=-550)exit 1;returned=1} END{if(!clicked || !returned)exit 1}' "$tmp/log"
echo 'Clicks received at both expected endpoints'
for cmd in L+ L- R+ R-; do grep -F "test: \"$cmd\"" "$tmp/log"; done
test "$(grep -Fc 'test: "R-"' "$tmp/log")" -eq 2
