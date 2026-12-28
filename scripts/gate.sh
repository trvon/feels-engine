#!/usr/bin/env bash
set -euo pipefail

# Tiered quality gate for Feels Engine (unit tests + jqwik invariants + store metadata +
# R8 keep-rule checks + lint + merged-manifest privacy contract + debug/androidTest build).
#
# Usage:
#   ./scripts/gate.sh --fast   # Branch pre-push gate (~15-30s)
#   ./scripts/gate.sh --full   # Release tag / pre-deploy gate

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT_DIR"

MODE="fast"
while [[ $# -gt 0 ]]; do
  case "$1" in
    --fast) MODE="fast"; shift ;;
    --full) MODE="full"; shift ;;
    *) echo "[-] Unknown option: $1" >&2; exit 1 ;;
  esac
done

echo "=== Feels Engine Quality Gate ($MODE) ==="

echo "[1/3] Unit tests, jqwik invariants, manifest & design-language contracts..."
./gradlew :app:testDebugUnitTest --no-daemon

echo "[2/3] Play Store metadata limits & R8 keep-rule gates..."
python3 - <<'PY'
import sys
from pathlib import Path

meta = Path("fastlane/metadata/android/en-US")
limits = [
    ("title.txt", 30),
    ("short_description.txt", 80),
    ("full_description.txt", 4000),
]
for name, limit in limits:
    p = meta / name
    if not p.is_file():
        print(f"[-] Missing Play Store metadata: {p}", file=sys.stderr)
        sys.exit(1)
    n = len(p.read_text(encoding="utf-8").strip())
    if n == 0 or n > limit:
        print(f"[-] {p} has {n} chars (must be 1..{limit})", file=sys.stderr)
        sys.exit(1)
    print(f"[✓] {p}: {n}/{limit} chars")

rules = Path("app/proguard-rules.pro").read_text(encoding="utf-8")
required = [
    "extends androidx.work.ListenableWorker",
    "com.google.mlkit.genai.**",
    "com.google.android.apps.aicore.**",
    "com.google.mlkit.common.**",
    "com.google.mlkit.vision.segmentation.**",
    "com.google.firebase.components.ComponentRegistrar",
]
missing = [r for r in required if r not in rules]
if missing:
    print(f"[-] app/proguard-rules.pro missing required R8 keep rules: {missing}", file=sys.stderr)
    sys.exit(1)
print("[✓] Android R8 keep rules verified (WorkManager/MLKit/AICore/Segmentation/Components).")

bp = Path("app/src/main/baseline-prof.txt")
if not bp.is_file() or not bp.read_text(encoding="utf-8").strip():
    print("[-] Missing or empty app/src/main/baseline-prof.txt", file=sys.stderr)
    sys.exit(1)
print("[✓] Baseline profile present.")
PY

echo "[3/3] Script syntax checks..."
bash -n scripts/release-probe.sh scripts/profile-release.sh scripts/release.sh scripts/gate.sh

if [[ "$MODE" == "full" ]]; then
  echo "[full 1/3] Lint, debug APK, and instrumentation test compilation..."
  ./gradlew :app:lintDebug :app:assembleDebug :app:compileDebugAndroidTestKotlin --no-daemon

  echo "[full 2/3] Merged manifest privacy contract (no INTERNET, no broad photo permissions)..."
  AAPT2=""
  if [[ -n "${ANDROID_HOME:-}" && -d "$ANDROID_HOME/build-tools" ]]; then
    AAPT2="$(ls -d "$ANDROID_HOME"/build-tools/* 2>/dev/null | sort -V | tail -1)/aapt2"
  fi
  if [[ -x "$AAPT2" ]]; then
    PERMS="$("$AAPT2" dump permissions app/build/outputs/apk/debug/app-debug.apk)"
    echo "$PERMS"
    if echo "$PERMS" | grep -E "android.permission.(INTERNET|READ_MEDIA_IMAGES|READ_MEDIA_VIDEO|READ_MEDIA_VISUAL_USER_SELECTED|READ_EXTERNAL_STORAGE|MANAGE_EXTERNAL_STORAGE)'"; then
      echo "[-] Debug APK declares a forbidden permission!" >&2
      exit 1
    fi
    echo "[✓] Merged APK permissions clean."
  else
    echo "[!] aapt2 not found under ANDROID_HOME; skipping binary APK permission dump."
  fi

  echo "[full 3/3] Play upload script dry-run self-check..."
  python3 -m py_compile scripts/upload_play.py
  echo "[✓] upload_play.py syntax OK."
fi

echo "[✓] Feels Engine Quality Gate ($MODE) passed!"
