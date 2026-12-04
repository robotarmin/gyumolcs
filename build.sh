#!/usr/bin/env bash
# Builds the optimized (R8) release APK, signed with the debug key so it can be sideloaded.
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/jdk/jdk-21}"
./gradlew assembleRelease
echo "APK: app/build/outputs/apk/release/app-release.apk"
if [[ "${1:-}" == "--install" ]]; then
  adb install -r app/build/outputs/apk/release/app-release.apk
fi
