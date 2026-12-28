#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.10"
# dependencies = [
#   "google-api-python-client>=2.140.0",
#   "google-auth>=2.34.0",
# ]
# ///
"""Upload a signed Android App Bundle (.aab) and release notes to Google Play,
or read back the current live track status.

Usage:
  uv run scripts/upload_play.py \
    --aab app/build/outputs/bundle/release/app-release.aab \
    --track internal \
    --notes fastlane/metadata/android/en-US/changelogs/1100.txt \
    --key ~/.config/fengine-release/play-service-account.json

  uv run scripts/upload_play.py \
    --read-track \
    --track production \
    --key ~/.config/fengine-release/play-service-account.json
"""

from __future__ import annotations

import argparse
import os
import sys
from pathlib import Path


def parse_args() -> argparse.Namespace:
    p = argparse.ArgumentParser(description="Upload signed AAB to Google Play Console")
    p.add_argument("--package", default="dev.fengine.wallpaper", help="Android applicationId")
    p.add_argument(
        "--aab",
        default="app/build/outputs/bundle/release/app-release.aab",
        help="Path to signed release .aab",
    )
    p.add_argument(
        "--track",
        default="internal",
        choices=["internal", "alpha", "beta", "production"],
        help="Google Play release track",
    )
    p.add_argument("--notes", default="", help="Path to en-US release notes file (<=500 chars)")
    p.add_argument(
        "--key",
        default=os.path.expanduser("~/.config/fengine-release/play-service-account.json"),
        help="Path to Google Play Service Account JSON key",
    )
    p.add_argument("--status", default="completed", choices=["completed", "draft"])
    p.add_argument(
        "--read-track",
        action="store_true",
        help="Read back current releases on --track without uploading",
    )
    p.add_argument("--dry-run", action="store_true", help="Validate inputs without calling Play API")
    return p.parse_args()


def build_service(key_path: Path):
    from google.oauth2 import service_account
    from googleapiclient.discovery import build

    creds = service_account.Credentials.from_service_account_file(
        str(key_path),
        scopes=["https://www.googleapis.com/auth/androidpublisher"],
    )
    return build("androidpublisher", "v3", credentials=creds, cache_discovery=False)


def main() -> int:
    args = parse_args()
    key_path = Path(args.key).expanduser().resolve()

    if args.read_track:
        if args.dry_run:
            print(f"[dry-run] Would read track '{args.track}' for {args.package} using {key_path}")
            return 0
        if not key_path.is_file():
            print(f"[-] Missing Play Service Account JSON: {key_path}", file=sys.stderr)
            return 1
        service = build_service(key_path)
        edits = service.edits()
        edit_id = edits.insert(body={}, packageName=args.package).execute()["id"]
        track = edits.tracks().get(
            packageName=args.package, editId=edit_id, track=args.track
        ).execute()
        edits.delete(packageName=args.package, editId=edit_id).execute()
        print(f"Track '{args.track}' ({args.package}):")
        for rel in track.get("releases", []):
            print(
                f"  name={rel.get('name', '-')} versionCodes={rel.get('versionCodes', [])} "
                f"status={rel.get('status', '-')}"
            )
        return 0

    aab_path = Path(args.aab).expanduser().resolve()
    if not aab_path.is_file():
        print(f"[-] AAB not found: {aab_path}", file=sys.stderr)
        return 1

    release_notes = ""
    if args.notes:
        notes_path = Path(args.notes).expanduser().resolve()
        if not notes_path.is_file():
            print(f"[-] Release notes file not found: {notes_path}", file=sys.stderr)
            return 1
        release_notes = notes_path.read_text(encoding="utf-8").strip()
        if len(release_notes) > 500:
            print(
                f"[-] Release notes exceed Play Console 500-char limit ({len(release_notes)} chars): {notes_path}",
                file=sys.stderr,
            )
            return 1

    if args.dry_run:
        print(f"[dry-run] Would upload {aab_path} ({aab_path.stat().st_size / (1024*1024):.1f} MB)")
        print(f"[dry-run] Package: {args.package} | Track: {args.track} | Status: {args.status}")
        print(f"[dry-run] Key: {key_path} (exists={key_path.is_file()})")
        if release_notes:
            print(f"[dry-run] Notes ({len(release_notes)} chars): {release_notes.splitlines()[0]}")
        return 0

    if not key_path.is_file():
        print(
            f"[-] Missing Play Service Account JSON: {key_path}\n"
            "    Download from Play Console -> Users & permissions -> Service accounts.",
            file=sys.stderr,
        )
        return 1

    from googleapiclient.http import MediaFileUpload

    service = build_service(key_path)
    edits = service.edits()

    edit = edits.insert(body={}, packageName=args.package).execute()
    edit_id = edit["id"]
    print(f"[+] Created Play edit: {edit_id}")

    media = MediaFileUpload(str(aab_path), mimetype="application/octet-stream", resumable=True)
    bundle = edits.bundles().upload(
        packageName=args.package,
        editId=edit_id,
        media_body=media,
    ).execute()
    version_code = bundle["versionCode"]
    print(f"[+] Uploaded AAB versionCode={version_code}")

    release_body: dict = {
        "versionCodes": [str(version_code)],
        "status": args.status,
    }
    if release_notes:
        release_body["releaseNotes"] = [{"language": "en-US", "text": release_notes}]

    edits.tracks().update(
        packageName=args.package,
        editId=edit_id,
        track=args.track,
        body={"releases": [release_body]},
    ).execute()
    edits.commit(packageName=args.package, editId=edit_id).execute()
    print(f"[✓] Committed Play release versionCode={version_code} to track '{args.track}'")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
