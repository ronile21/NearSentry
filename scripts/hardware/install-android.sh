#!/usr/bin/env bash
# Installs (in place, keeping data) on the single connected device and launches the app.
set -euo pipefail
cd "$(dirname "$0")/../.."
adb get-state >/dev/null
adb install -r app/build/app/outputs/flutter-apk/app-debug.apk
adb shell am start -n com.nearsentry.app/.MainActivity
adb shell getprop ro.product.model
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.sdk
