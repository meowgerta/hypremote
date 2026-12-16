#!/usr/bin/env bash
set -euo pipefail
checks=$(realpath "$(dirname "$0")/tools.sha256")
function fetchJar() {
    curl -fsSL --retry 3 "https://repo.maven.apache.org/maven2/$1/$2/$3/$2-$3.jar" -o "${4:-$2}.jar"
}
fetchJar org/jetbrains/kotlin kotlin-compiler-embeddable 2.0.21
fetchJar org/jetbrains/kotlin kotlin-stdlib 2.0.21
fetchJar org/jetbrains/kotlin kotlin-script-runtime 2.0.21
fetchJar org/jetbrains/kotlin kotlin-reflect 1.6.10
fetchJar org/jetbrains/intellij/deps trove4j 1.0.20200330
fetchJar org/jetbrains/kotlinx kotlinx-coroutines-core-jvm 1.8.0
fetchJar org/jetbrains annotations 13.0
fetchJar com/google/zxing core 3.5.3 zxing
curl -fsSL --retry 3 https://dl.google.com/android/repository/build-tools_r35_linux.zip -o tools.zip
curl -fsSL --retry 3 https://dl.google.com/android/repository/platform-35_r02.zip -o platform.zip
sha256sum --check "$checks"
unzip -qo tools.zip
unzip -qo platform.zip
