# 05 — Cloudflare R2 Exercise Media & Catalog Setup

GymCoach keeps the APK tiny and offline-first by streaming exercise demos (`.webp`, animated `.webp`, `.gif`, `.png`, `.jpg`) and optional expanded exercise catalogs (`catalog.json`, including `yuhonas/free-exercise-db` format) directly from **Cloudflare R2** — with **zero egress fees** and automatic LRU disk caching on the phone.

## 1. Create the R2 Bucket
1. In the Cloudflare Dashboard → **R2 Object Storage** → **Create bucket** (e.g. `gymcoach-media`).
2. Under **Settings → Public Access**, enable either:
   - A custom domain (recommended, e.g. `https://media.yourdomain.com`), **or**
   - The `r2.dev` public development URL (e.g. `https://pub-xxxxxxxx.r2.dev`).

## 2. Upload Media & `catalog.json`
Use the included helper script [cloudflare_r2_sync.py](file:///Users/krish/Developer/tennis-engine/scripts/cloudflare_r2_sync.py):

```bash
# Preview commands first
python3 scripts/cloudflare_r2_sync.py \
  --bucket gymcoach-media \
  --media-dir ./my_exercise_media \
  --free-exercise-db ./exercises.json \
  --dry-run

# Upload for real (requires `wrangler login`)
python3 scripts/cloudflare_r2_sync.py \
  --bucket gymcoach-media \
  --media-dir ./my_exercise_media \
  --free-exercise-db ./exercises.json
```

### Expected Bucket Layout
```text
gymcoach-media/
├── catalog.json                (supports GymCoach format OR free-exercise-db JSON)
└── media/
    ├── bb_back_squat.webp      (static or animated WebP / GIF / PNG / JPG)
    ├── bb_bench_press.webp
    └── ...
```

## 3. Connect GymCoach App
1. Open **GymCoach → Profile & Engine Lab → Cloudflare R2 Media & Catalog**.
2. Paste your public bucket URL (e.g. `https://media.yourdomain.com`).
3. Tap **Sync Catalog** to merge your remote library (preserving all 16 built-in pose-check presets).
4. Optionally tap **Download Media Pack** on Wi-Fi to cache all demos locally for basement gyms (LRU evicted automatically at the configured cache cap, default `150 MB`).
