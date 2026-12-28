#!/usr/bin/env bash
# release-probe.sh <serial> [apk]
#
# Installs the minified release APK and exercises the paths R8 can break without any debug hook:
# open the app, ask ML Kit for Gemini Nano's status (the "find in a group" launch does that), and
# check the crash buffer. Release builds 0.9.0 and 0.9.1 failed here with a NullPointerException
# from Generation.getClient() that debug builds never showed. An emulator has no AICore, so any
# clean answer or GenAiException passes; R8-shaped errors fail.
set -u
S=${1:?serial}
APK=${2:-app/build/outputs/apk/release/app-release.apk}
PKG=dev.fengine.wallpaper
fail() { echo "FAIL $1"; exit 1; }

adb -s "$S" uninstall $PKG >/dev/null 2>&1
adb -s "$S" install -r "$APK" >/dev/null || fail "install"
adb -s "$S" logcat -c
adb -s "$S" logcat -b crash -c 2>/dev/null
adb -s "$S" shell am start -W -n $PKG/.MainActivity --es $PKG.FIND_IN probe >/dev/null 2>&1

answer=""
for _ in $(seq 1 30); do
  log=$(adb -s "$S" logcat -d -v brief 2>/dev/null)
  if echo "$log" | grep -q "NanoMatcher.*checkStatus="; then answer=status; break; fi
  if echo "$log" | grep -q "Gemini Nano status failed"; then answer=error; break; fi
  sleep 2
done
[ -n "$answer" ] || fail "no Gemini Nano status answer in 60 s"

if [ "$answer" = error ]; then
  why=$(adb -s "$S" logcat -d -v brief | grep -A1 "Gemini Nano status failed" | tail -1)
  echo "status error: $why"
  echo "$why" | grep -qE "NullPointerException|ClassNotFoundException|NoClassDefFoundError|NoSuchMethodError|NoSuchFieldError|AbstractMethodError|ClassCastException|ExceptionInInitializerError" \
    && fail "R8-shaped error from ML Kit: $why"
fi
echo "PASS gemini-status ($answer)"

# Post-launch UI check: verify Home renders, open Settings via uiautomator bounds, and return.
DUMP=/sdcard/fengine_release_probe.xml
find_center() {
  local target=$1
  adb -s "$S" shell uiautomator dump "$DUMP" >/dev/null 2>&1 || return 1
  adb -s "$S" shell cat "$DUMP" 2>/dev/null | python3 -c '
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
' "$target"
}

settings_xy=""
for _ in $(seq 1 5); do
  if settings_xy=$(find_center "Settings"); then break; fi
  sleep 1
done

if [ -n "$settings_xy" ]; then
  # shellcheck disable=SC2086
  adb -s "$S" shell input tap $settings_xy >/dev/null 2>&1
  sleep 1.5
  back_xy=$(find_center "Back" || true)
  [ -n "$back_xy" ] || fail "Settings did not render after tap"
  # shellcheck disable=SC2086
  adb -s "$S" shell input tap $back_xy >/dev/null 2>&1
  sleep 1
  echo "PASS ui-settings"
else
  home_xy=$(find_center "FEELS ENGINE" || true)
  [ -n "$home_xy" ] || fail "Home UI did not render (neither Settings nor FEELS ENGINE found)"
  echo "PASS ui-home"
fi
adb -s "$S" shell rm -f "$DUMP" >/dev/null 2>&1 || true

# Check logcat for R8-shaped errors in SubjectCutout, ClockRenderer, or Compose (and any ANR).
full_log=$(adb -s "$S" logcat -d -v brief 2>/dev/null)
r8_err=$(
  echo "$full_log" \
    | grep -v "Gemini Nano status failed" \
    | grep -E "SubjectCutout|ClockRenderer|androidx\.compose|dev\.fengine\.wallpaper" \
    | grep -E "NullPointerException|ClassNotFoundException|NoClassDefFoundError|NoSuchMethodError|NoSuchFieldError|AbstractMethodError|ClassCastException|ExceptionInInitializerError" \
    | head -3
)
[ -z "$r8_err" ] || fail "R8-shaped error in logcat: $r8_err"
anr=$(echo "$full_log" | grep -E "ANR in $PKG" | head -1)
[ -z "$anr" ] || fail "ANR detected: $anr"
echo "PASS r8-log-check"

crash=$(adb -s "$S" logcat -d -b crash 2>/dev/null | grep -A3 "Process: $PKG" | head -4)
[ -z "$crash" ] || fail "crash: $crash"
adb -s "$S" shell pidof $PKG >/dev/null || fail "process not running after launch"
echo "PASS no-crash"
