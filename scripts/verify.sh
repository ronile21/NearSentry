#!/usr/bin/env bash
# Local equivalent of CI. Requires dart/flutter on PATH, ANDROID_HOME set, python3.
# Hardware validation and Garmin compilation are NOT performed here (see HARDWARE_VALIDATION_PLAN.md).
set -euo pipefail
cd "$(dirname "$0")/.."

python3 scripts/check-version-consistency.py
python3 scripts/sync-agents.py --check
python3 scripts/check-no-network.py
python3 scripts/check-monkeyc-static.py

(cd packages/domain && dart pub get && dart format --output=none --set-exit-if-changed . && dart analyze && dart test)

(cd app && flutter pub get && dart format --output=none --set-exit-if-changed lib test \
  && flutter analyze && flutter test)

# The APK build also generates the (git-ignored) Gradle wrapper and local.properties.
(cd app && flutter build apk --debug)

(cd app/android && ./gradlew :sentry:testDebugUnitTest :sentry:createDebugUnitTestCoverageReport --console=plain)
python3 scripts/check-coverage.py
echo "verify.sh: all automated checks passed"
