#!/usr/bin/env bash
set -euo pipefail

# Local Android release pipeline for Feels Engine (modeled on yams-app/tool/release.sh).
#
# Usage:
#   ./scripts/release.sh v0.11.0 [options]
#
# Options:
#   --track <internal|alpha|beta|production>  Google Play track (default: internal)
#   --upload                                  Upload signed AAB + notes to Google Play
#   --tag                                     Commit version bump and create annotated git tag vX.Y.Z
#   --skip-bump                               Do not edit app/build.gradle.kts / manifest
#   --skip-tests                              Skip scripts/gate.sh --full
#   --dry-run                                 Print planned actions & validate config without mutating/uploading

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT_DIR"

ENV_FILE="${FENGINE_RELEASE_ENV:-$HOME/.config/fengine-release/env}"
if [[ -f "$ENV_FILE" ]]; then
  # shellcheck disable=SC1090
  source "$ENV_FILE"
fi

TAG="${1:-}"
if [[ -z "$TAG" || "$TAG" == -* ]]; then
  echo "Usage: ./scripts/release.sh vX.Y.Z [--track internal|beta|production] [--upload] [--tag] [--dry-run]" >&2
  exit 1
fi
shift

VERSION="${TAG#v}"
if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "[-] Tag must match vMAJOR.MINOR.PATCH (got: $TAG)" >&2
  exit 1
fi

IFS='.' read -r MAJOR MINOR PATCH <<< "$VERSION"
VERSION_CODE=$((MAJOR * 10000 + MINOR * 100 + PATCH))

TRACK="${PLAY_TRACK:-internal}"
DO_UPLOAD=0
DO_TAG=0
SKIP_BUMP=0
SKIP_TESTS=0
DRY_RUN=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --track) TRACK="$2"; shift 2 ;;
    --upload) DO_UPLOAD=1; shift ;;
    --tag) DO_TAG=1; shift ;;
    --skip-bump) SKIP_BUMP=1; shift ;;
    --skip-tests) SKIP_TESTS=1; shift ;;
    --dry-run) DRY_RUN=1; shift ;;
    *) echo "[-] Unknown option: $1" >&2; exit 1 ;;
  esac
done

MAX_AAB_MB="${MAX_AAB_MB:-50}"
PLAY_KEY="${PLAY_SERVICE_ACCOUNT_JSON:-$HOME/.config/fengine-release/play-service-account.json}"
CHANGELOG_FILE="fastlane/metadata/android/en-US/changelogs/${VERSION_CODE}.txt"

run_cmd() {
  if [[ "$DRY_RUN" -eq 1 ]]; then
    echo "[dry-run] $*"
  else
    "$@"
  fi
}

echo "=== Feels Engine Local Release: $TAG (versionCode $VERSION_CODE) ==="
echo "  Track:     $TRACK"
echo "  Upload:    $([[ $DO_UPLOAD -eq 1 ]] && echo yes || echo no)"
echo "  Changelog: $CHANGELOG_FILE"

# Stage 1: Version bump & changelog check
echo "[1/4] Checking version ($VERSION / $VERSION_CODE) & changelog..."
if [[ "$SKIP_BUMP" -eq 0 ]]; then
  if [[ "$DRY_RUN" -eq 1 ]]; then
    echo "[dry-run] Would set appVersion = \"$VERSION\" in app/build.gradle.kts and .release-please-manifest.json"
  else
    python3 - "$VERSION" <<'PY'
import json, re, sys
from pathlib import Path

ver = sys.argv[1]
gradle = Path("app/build.gradle.kts")
updated, count = re.subn(
    r'val appVersion = "[^"]+" // x-release-please-version',
    f'val appVersion = "{ver}" // x-release-please-version',
    gradle.read_text(encoding="utf-8"),
    count=1,
)
if count != 1:
    print("[-] Could not find appVersion line in app/build.gradle.kts", file=sys.stderr)
    sys.exit(1)
gradle.write_text(updated, encoding="utf-8")

manifest = Path(".release-please-manifest.json")
manifest.write_text(json.dumps({".": ver}, indent=2) + "\n", encoding="utf-8")
PY
  fi
fi

if [[ ! -f "$CHANGELOG_FILE" ]]; then
  echo "[!] Missing changelog: $CHANGELOG_FILE"
  if [[ "$DRY_RUN" -eq 0 ]]; then
    echo "[-] Create $CHANGELOG_FILE (<=500 chars) before releasing." >&2
    exit 1
  fi
else
  CHAR_COUNT="$(wc -m < "$CHANGELOG_FILE" | tr -d ' ')"
  if [[ "$CHAR_COUNT" -gt 500 ]]; then
    echo "[-] $CHANGELOG_FILE is $CHAR_COUNT chars (Play Console limit is 500)." >&2
    exit 1
  fi
  echo "[✓] Changelog OK ($CHAR_COUNT / 500 chars)"
fi

# Stage 2: Full quality gate
if [[ "$SKIP_TESTS" -eq 0 ]]; then
  echo "[2/4] Running full quality gate..."
  run_cmd "$ROOT_DIR/scripts/gate.sh" --full
fi

# Stage 3: Signed release APK + AAB + signature & size verification
echo "[3/4] Building signed release APK and Play bundle..."
AAB_PATH="app/build/outputs/bundle/release/app-release.aab"
APK_PATH="app/build/outputs/apk/release/app-release.apk"

run_cmd ./gradlew :app:assembleRelease :app:bundleRelease --no-daemon

if [[ "$DRY_RUN" -eq 1 ]]; then
  echo "[dry-run] Would verify jarsigner on $AAB_PATH and size <= ${MAX_AAB_MB} MB"
else
  jarsigner -verify "$AAB_PATH" >/dev/null
  python3 - "$AAB_PATH" "$MAX_AAB_MB" <<'PY'
import sys
from pathlib import Path

aab = Path(sys.argv[1])
max_mb = float(sys.argv[2])
if not aab.is_file():
    print(f"[-] Missing AAB artifact: {aab}", file=sys.stderr)
    sys.exit(1)
size_mb = aab.stat().st_size / (1024 * 1024)
print(f"[✓] Release AAB signed & verified: {size_mb:.2f} MB (ceiling: {max_mb:.0f} MB)")
if size_mb > max_mb:
    print(f"[-] AAB size {size_mb:.2f} MB exceeds MAX_AAB_MB={max_mb:.0f} MB!", file=sys.stderr)
    sys.exit(1)
PY
fi

# Optional commit & tag
if [[ "$DO_TAG" -eq 1 ]]; then
  echo "[+] Committing release metadata and tagging $TAG..."
  run_cmd git add app/build.gradle.kts .release-please-manifest.json CHANGELOG.md "$CHANGELOG_FILE"
  run_cmd git commit -m "chore(release): $TAG (versionCode $VERSION_CODE)"
  run_cmd git tag -a "$TAG" -m "Release $TAG (versionCode $VERSION_CODE)"
fi

# Stage 4: Play Console upload & read-back verification
if [[ "$DO_UPLOAD" -eq 1 ]]; then
  echo "[4/4] Uploading to Google Play ($TRACK)..."
  PLAY_ARGS=(--aab "$AAB_PATH" --track "$TRACK" --key "$PLAY_KEY")
  [[ -f "$CHANGELOG_FILE" ]] && PLAY_ARGS+=(--notes "$CHANGELOG_FILE")
  [[ "$DRY_RUN" -eq 1 ]] && PLAY_ARGS+=(--dry-run)
  uv run scripts/upload_play.py "${PLAY_ARGS[@]}"
  if [[ "$DRY_RUN" -eq 0 ]]; then
    uv run scripts/upload_play.py --read-track --track "$TRACK" --key "$PLAY_KEY"
  fi
else
  echo "[4/4] Upload skipped (pass --upload to publish to Play Console)."
fi

echo "[✓] Release pipeline complete for $TAG (versionCode $VERSION_CODE)."
