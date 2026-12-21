#!/usr/bin/env python3
"""
Builds a normalized catalog.json for GymCoach and uploads exercise media + catalog.json
to a Cloudflare R2 bucket via Wrangler CLI (`npx wrangler r2 object put`).

Usage:
  python3 scripts/cloudflare_r2_sync.py \
      --bucket gymcoach-media \
      --media-dir ./assets/media \
      --free-exercise-db ./exercises.json \
      --out ./build_r2/catalog.json \
      --dry-run
"""
import argparse
import json
import mimetypes
import subprocess
from pathlib import Path

MEDIA_EXTS = {".webp", ".gif", ".png", ".jpg", ".jpeg"}


def normalize_id(raw: str) -> str:
    return "".join(ch if ch.isalnum() else "_" for ch in raw.lower()).strip("_")


def build_catalog(media_dir: Path | None, source_json: Path | None, media_prefix: str) -> dict:
    exercises = []
    if source_json and source_json.exists():
        raw = json.loads(source_json.read_text(encoding="utf-8"))
        if isinstance(raw, dict):
            exercises = raw.get("exercises", raw.get("items", []))
        elif isinstance(raw, list):
            exercises = raw

    media_files = {}
    if media_dir and media_dir.exists():
        for p in sorted(media_dir.rglob("*")):
            if p.is_file() and p.suffix.lower() in MEDIA_EXTS:
                rel = p.relative_to(media_dir).as_posix()
                media_files[normalize_id(p.stem)] = f"{media_prefix.strip('/')}/{rel}"

    # Attach discovered media files if matching exercise IDs exist
    for ex in exercises:
        if not isinstance(ex, dict):
            continue
        eid = normalize_id(str(ex.get("id", "")))
        if eid in media_files and not ex.get("media_path"):
            ex["media_path"] = media_files[eid]

    return {"version": 1, "exercises": exercises}


def upload_r2(bucket: str, remote_key: str, local_file: Path, content_type: str, dry_run: bool) -> None:
    cmd = [
        "npx", "wrangler", "r2", "object", "put",
        f"{bucket}/{remote_key}",
        "--file", str(local_file),
        "--content-type", content_type,
        "--cache-control", "public, max-age=31536000, immutable" if remote_key != "catalog.json" else "public, max-age=300",
        "--remote",
    ]
    if dry_run:
        print("[DRY-RUN]", " ".join(cmd))
        return
    subprocess.run(cmd, check=True)


def main() -> None:
    parser = argparse.ArgumentParser(description="Sync GymCoach exercise media and catalog.json to Cloudflare R2")
    parser.add_argument("--bucket", required=True, help="Cloudflare R2 bucket name")
    parser.add_argument("--media-dir", type=Path, help="Local folder containing .webp/.gif/.png/.jpg demos")
    parser.add_argument("--free-exercise-db", type=Path, help="Optional free-exercise-db exercises.json or catalog.json")
    parser.add_argument("--media-prefix", default="media", help="R2 object prefix for media files (default: media)")
    parser.add_argument("--out", type=Path, default=Path("build_r2/catalog.json"), help="Output catalog.json path")
    parser.add_argument("--dry-run", action="store_true", help="Print wrangler commands without uploading")
    args = parser.parse_args()

    catalog = build_catalog(args.media_dir, args.free_exercise_db, args.media_prefix)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(catalog, indent=2), encoding="utf-8")
    print(f"Wrote {len(catalog['exercises'])} exercises to {args.out}")

    upload_r2(args.bucket, "catalog.json", args.out, "application/json", args.dry_run)

    if args.media_dir and args.media_dir.exists():
        count = 0
        for p in sorted(args.media_dir.rglob("*")):
            if p.is_file() and p.suffix.lower() in MEDIA_EXTS:
                rel = p.relative_to(args.media_dir).as_posix()
                ctype = mimetypes.guess_type(p.name)[0] or "application/octet-stream"
                upload_r2(args.bucket, f"{args.media_prefix.strip('/')}/{rel}", p, ctype, args.dry_run)
                count += 1
        print(f"Processed {count} media file(s).")


if __name__ == "__main__":
    main()
