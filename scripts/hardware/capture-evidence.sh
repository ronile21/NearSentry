#!/usr/bin/env bash
# Usage: capture-evidence.sh HV-LIFE-02
# Captures filtered logcat plus state dumps for one hardware case. Stop with Ctrl-C.
set -euo pipefail
case_id="${1:?usage: capture-evidence.sh <case-id>}"
dir="evidence/${case_id}-$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p "$dir"
adb shell getprop > "$dir/device-props.txt"
git rev-parse HEAD > "$dir/commit.txt"
adb shell dumpsys deviceidle > "$dir/deviceidle-start.txt" || true
adb shell dumpsys battery > "$dir/battery-start.txt" || true
adb logcat -c
trap 'adb shell dumpsys deviceidle > "$dir/deviceidle-end.txt" || true
      adb shell dumpsys battery > "$dir/battery-end.txt" || true
      adb shell dumpsys notification --noredact > "$dir/notifications-end.txt" || true
      adb exec-out run-as com.nearsentry.app cat shared_prefs/nearsentry.xml > "$dir/nearsentry-store.xml" 2>/dev/null || true
      echo "evidence written to $dir"' EXIT
adb logcat -v threadtime -s NearSentryAlarm:V NearSentryHealth:V NearSentryWatch:V AndroidRuntime:E ActivityManager:I | tee "$dir/logcat.txt"
