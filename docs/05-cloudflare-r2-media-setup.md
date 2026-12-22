# 05 — Cloudflare R2 Exercise Media & Catalog Setup

GymCoach keeps the APK tiny and offline-first by streaming exercise demos (`.webp` stills **and** muted looping `.mp4` clips) and the curated catalog (`catalog.json`) directly from **Cloudflare R2** — with **zero egress fees** and automatic LRU disk caching on the phone.

## Live Bucket Configuration (Pre-Configured in App)
- **Bucket Name:** `gymcoach-media`
- **Public Base URL:** `https://pub-4fc369c316ee4ef6ae61898ac43602dc.r2.dev`
- **Catalog URL:** `https://pub-4fc369c316ee4ef6ae61898ac43602dc.r2.dev/catalog.json`
- **Published Catalog:** **248 entries** (`48` GymCoach built-in overlays + **`200` curated top exercises** balanced across all muscle groups), `~173 KB` minified JSON.
- **Uploaded Media:** **All 400/400** Top-200 `.webp` stills and `.mp4` clips (plus ~7,000+ additional openGym media files already retained in the bucket).
- **Default in App:** Configured as `CloudflareMediaConfig.DEFAULT_BASE_URL` in [WorkoutModels.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/tracker/WorkoutModels.kt) — GymCoach auto-syncs `catalog.json` on first launch.

## Bucket Layout
```text
gymcoach-media/
├── catalog.json                (48 GymCoach built-in overlays + 200 curated exercises, ~173 KB)
└── media/
    ├── still/
    │   ├── 0001.webp           (WebP stills, Cache-Control: immutable)
    │   └── ...
    └── clip/
        ├── 0001.mp4            (muted looping MP4 clips, Cache-Control: immutable)
        └── ...
```

## Uploading / Expanding with `--top-n`
[cloudflare_r2_sync.py](file:///Users/krish/Developer/tennis-engine/scripts/cloudflare_r2_sync.py) reuses your `npx wrangler login` token with a `3.9 req/s` rate limiter (matching Cloudflare's `1,200 / 300s` REST API gateway cap) and resume checkpoint:

```bash
# Publish curated Top 200 (or increase --top-n anytime to expand)
python3 scripts/cloudflare_r2_sync.py \
  --bucket gymcoach-media \
  --account-id f02ec2407bca11a7f93aa31704ead649 \
  --opengym-catalogue /path/to/openGym/catalogue \
  --out /tmp/r2_build/catalog.json \
  --checkpoint /tmp/r2_build/uploaded.txt \
  --top-n 200 \
  --workers 8 \
  --rate 3.9
```
