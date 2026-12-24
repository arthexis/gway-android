#!/usr/bin/env bash
# Runs inside android-emulator-runner, while adb still has a live emulator.
set -euo pipefail
profile="${1:-phone}"
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
diagnostics="$repo_root/build/compose-ui-diagnostics"
mkdir -p "$diagnostics"

case "$profile" in
  phone) ;;
  signer-api28)
    test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 28
    cd "$repo_root"
    gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace \
      -Pandroid.testInstrumentationRunnerArguments.class=com.arthexis.gwayremote.ArchiveSignerTest
    python3 - <<'PY'
from pathlib import Path
from xml.etree import ElementTree

results = [
    case for report in Path("app/build/outputs/androidTest-results").rglob("TEST-*.xml")
    for case in ElementTree.parse(report).iter("testcase")
    if case.get("classname") == "com.arthexis.gwayremote.ArchiveSignerTest"
    and case.get("name") == "archiveExposesSameCurrentSignersAsInstalledPackage"
]
if len(results) != 1 or any(child.tag in {"skipped", "failure", "error"} for child in results[0]):
    raise SystemExit("Expected one passing archive signer test on API 28")
PY
    exit 0
    ;;
  narrow)
    adb shell wm size 720x1560
    adb shell wm density 320
    ;;
  tablet)
    adb shell wm size 1600x2400
    adb shell wm density 320
    ;;
  large-text)
    adb shell settings put system font_scale 1.5
    ;;
  *) echo "Unsupported UI profile: $profile" >&2; exit 2 ;;
esac

collect_evidence() {
  status=$?
  trap - EXIT
  adb logcat -d -v threadtime > "$diagnostics/logcat.txt" 2>/dev/null || true
  adb shell wm size > "$diagnostics/screen-size.txt" 2>/dev/null || true
  adb shell wm density > "$diagnostics/screen-density.txt" 2>/dev/null || true
  adb shell settings get system font_scale > "$diagnostics/font-scale.txt" 2>/dev/null || true
  if (( status != 0 )); then
    adb exec-out screencap -p > "$diagnostics/failure-screen.png" 2>/dev/null || true
  fi
  adb shell wm size reset >/dev/null 2>&1 || true
  adb shell wm density reset >/dev/null 2>&1 || true
  adb shell settings put system font_scale 1.0 >/dev/null 2>&1 || true
  exit "$status"
}
trap collect_evidence EXIT
cd "$repo_root"
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace
