#!/usr/bin/env bash
# Builds the debug APK validated on hardware. Requires Flutter and the Android SDK.
set -euo pipefail
cd "$(dirname "$0")/../../app"
flutter pub get
flutter build apk --debug
sha256sum build/app/outputs/flutter-apk/app-debug.apk | tee ../scripts/hardware/last-apk.sha256
git -C .. rev-parse HEAD | tee ../scripts/hardware/last-commit.txt
