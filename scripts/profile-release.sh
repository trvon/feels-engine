#!/usr/bin/env bash
# profile-release.sh <serial> [apk]
#
# Repeatable profiler for a minified release build (./gradlew assembleRelease -PciDebugSigning)
# on an emulator or phone. If [apk] is passed, installs it first; otherwise profiles the already
# installed dev.fengine.wallpaper package.
#
# Measures:
#   1. 5 cold starts (am force-stop + am start -W): min / median / max TotalTime.
#   2. 5 Home -> Settings -> Back cycles (bounds via uiautomator dump): gfxinfo Janky frames and
#      50th/95th/99th percentiles, plus TOTAL PSS / Native Heap / Graphics from dumpsys meminfo.
#   3. Whether PhotoWallpaperService is bound in the same process.
set -euo pipefail

S=${1:?usage: profile-release.sh <serial> [apk]}
APK=${2:-}
PKG=dev.fengine.wallpaper
ACT="$PKG/.MainActivity"
DUMP=/sdcard/fengine_profile_release.xml
COLD_RUNS=5
NAV_CYCLES=5

fail() { echo "FAIL: $1" >&2; exit 1; }
cleanup() { adb -s "$S" shell rm -f "$DUMP" >/dev/null 2>&1 || true; }
trap cleanup EXIT

if [ -n "$APK" ]; then
  [ -f "$APK" ] || fail "APK not found: $APK"
  echo "Installing $APK on $S..."
  adb -s "$S" install -r "$APK" >/dev/null
fi

adb -s "$S" shell pm path "$PKG" >/dev/null 2>&1 || fail "$PKG is not installed on $S"

find_center() {
  local target=$1
  local attempt
  for attempt in 1 2 3 4 5; do
    if adb -s "$S" shell uiautomator dump "$DUMP" >/dev/null 2>&1; then
      local xy
      if xy=$(adb -s "$S" shell cat "$DUMP" 2>/dev/null | python3 -c '
import re, sys, xml.etree.ElementTree as ET
target = sys.argv[1]
raw = sys.stdin.read()
start = raw.find("<hierarchy")
if start < 0:
    sys.exit(1)
root = ET.fromstring(raw[start:])
for node in root.iter("node"):
    if node.attrib.get("text") == target:
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.exit(0)
sys.exit(1)
' "$target"); then
        echo "$xy"
        return 0
      fi
    fi
    sleep 0.5
  done
  return 1
}

echo "=== Cold starts ($COLD_RUNS runs) ==="
times=()
for i in $(seq 1 "$COLD_RUNS"); do
  adb -s "$S" shell am force-stop "$PKG"
  sleep 1
  out=$(adb -s "$S" shell am start -W -n "$ACT" 2>&1 | tr -d '\r')
  total=$(echo "$out" | awk -F': ' '/^TotalTime:/ {print $2; exit}')
  [ -n "$total" ] || fail "could not parse TotalTime on run $i: $out"
  times+=("$total")
  echo "  run $i: ${total} ms"
done

stats=$(printf '%s\n' "${times[@]}" | sort -n | awk '
  { a[NR] = $1 }
  END {
    min = a[1]
    max = a[NR]
    if (NR % 2 == 1) med = a[(NR + 1) / 2]
    else med = (a[NR / 2] + a[NR / 2 + 1]) / 2
    printf "min=%d ms  median=%d ms  max=%d ms", min, med, max
  }
')
echo "Cold start TotalTime: $stats"

echo ""
echo "=== Home -> Settings -> Back ($NAV_CYCLES cycles) ==="
sleep 1
adb -s "$S" shell dumpsys gfxinfo "$PKG" reset >/dev/null

for i in $(seq 1 "$NAV_CYCLES"); do
  settings_xy=$(find_center "Settings") || fail "Settings button not found on cycle $i"
  # shellcheck disable=SC2086
  adb -s "$S" shell input tap $settings_xy
  sleep 0.8

  back_xy=$(find_center "Back") || fail "Back button not found on cycle $i"
  # shellcheck disable=SC2086
  adb -s "$S" shell input tap $back_xy
  sleep 0.8
done

gfx=$(adb -s "$S" shell dumpsys gfxinfo "$PKG" | tr -d '\r')
echo "$gfx" | grep -E "Total frames rendered:|Janky frames:|50th percentile:|95th percentile:|99th percentile:" || true

echo ""
echo "=== Memory (dumpsys meminfo) ==="
mem=$(adb -s "$S" shell dumpsys meminfo "$PKG" | tr -d '\r')
echo "$mem" | grep -E "Native Heap|Java Heap|Graphics|TOTAL PSS" | head -5 || true

bound=$(adb -s "$S" shell dumpsys wallpaper 2>/dev/null | grep -c "dev.fengine.wallpaper.wallpaper.live.PhotoWallpaperService" || true)
if [ "${bound:-0}" -gt 0 ]; then
  echo "Live engine note: PhotoWallpaperService is bound ($bound match); meminfo above includes live wallpaper surfaces and bitmaps."
else
  echo "Live engine note: PhotoWallpaperService is not bound (app UI process only)."
fi
