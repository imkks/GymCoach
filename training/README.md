# GymCoach Top-200 Biomechanical Reference Trainer

One-time offline training pipeline that pulls real-human gym exercise videos from public datasets/APIs for the **Top 200 most popular exercises**, extracts biomechanical joint-angle standards, **discards the raw videos immediately**, and saves compact comparison parameters to:

- `source_of_truth.json` / `source_of_truth.csv` — Flat multi-dataset average-value benchmark table (per-joint start/peak/lockout/ROM/std, tempo, tolerance, dataset/rep counts, and `truth_tier`)
- `standards.json` — Master JSON catalog (50-point canonical median & mean curves, std/p10/p90 bands, joint stats, tempo stats, tolerances)
- `standards.sqlite` — Relational SQLite DB (`exercise_standards`, `joint_standards`, `source_of_truth`, `training_runs`)
- `android_templates/<id>.json` — Drop-in files strictly matching Android `ReferenceTemplate.fromJson()`
- `coverage_report.json` — Coverage breakdown across all 200 exercises and truth tiers

### Truth Tiers (Automatic Source Priority)
Real videos **always** take priority over static photo pairs:
1. **`gold_multi_video`** — 2+ accepted real video clips and 5+ clean reps (data-driven `tolerance_deg`)
2. **`silver_single_video`** — 1+ accepted real video clip
3. **`bronze_photo_pair`** — Public-domain `yuhonas/free-exercise-db` real-human start/peak photo pair fallback (interpolated trajectory, capped `quality_score <= 65`, `tolerance_deg = 16.0°`)

Ranks **1–48** use the exact built-in IDs from `ExerciseCatalog.kt`.

## Setup

Core math, SQLite/JSON storage, comparison, and unit tests run with **Python stdlib + NumPy** only.  
To extract poses from real `.mp4`/`.mov` videos, install the vision dependencies:

```bash
pip install -r training/requirements.txt
```

## Google Colab (GPU)

Open [colab_train_top200.ipynb](file:///Users/krish/Developer/tennis-engine/training/colab_train_top200.ipynb) in Google Colab (**Runtime → Change runtime type → T4 GPU**). It automatically:
- Swaps CPU `onnxruntime` for `onnxruntime-gpu` (`CUDAExecutionProvider`) and caches the `rtmlib` model once on GPU across all clips.
- Pulls `wger` API + Kaggle `workoutfitness-video` (via `kagglehub`) + optional `PEXELS_API_KEY` / Drive folders.
- Checkpoints every 5 exercises with `--resume` so Colab disconnects never lose progress.
- Deletes downloaded raw videos immediately after pose extraction and zips the tiny standards bundle (`standards.json`, `standards.sqlite`, `android_templates/`).

Equivalent CLI invocation on a GPU machine:
```bash
python3 -m training.run_training \
  --sources wger,local \
  --local-dir /path/to/videos \
  --backend rtmlib \
  --device cuda \
  --rtmlib-mode balanced \
  --resume \
  --save-every 5 \
  --out-dir training/output
```

## Quickstart (Local / CPU)

### 1. Export the Top 200 Catalog
```bash
python3 -m training.run_training --list-top200 --out-dir training/output
```

### 2. Discover Public Videos (wger REST API + free-exercise-db metadata)
```bash
python3 -m training.run_training \
  --sources wger \
  --cross-ref-free-db \
  --discover-only \
  --out-dir training/output
```

### 3. Train from All Public Sources (wger + Kaggle + QEVD + MM-Fit + Fitness-AQA + free-exercise-db)
Supports:
- **`wger`** — Public REST API videos (automatic, no key needed)
- **`local`** — Kaggle `hasyimabdillah/workoutfitness-video`, `philosopher0808/gym-workoutexercises-video`, or any `<exercise_name>/*.mp4` folder
- **`qevd`** — Qualcomm Exercise Video Dataset (`--qevd-dir`; automatically slices segments & excludes `form_correction`/`mistake` events)
- **`mmfit`** — MM-Fit Zenodo `7672767` (`--mmfit-dir`; reads pre-extracted OpenPose-18 `*_pose_2d.npy` / `*_pose_3d.npy` + `*_labels.csv` directly without decoding video)
- **`fitness_aqa`** — Fitness-AQA (`--fitness-aqa-dir`; automatically skips clips flagged with posture errors)
- **`free_exercise_db_photos`** — Public-domain `yuhonas/free-exercise-db` start/peak real-human photo fallback
- **`pexels`** — Optional royalty-free fallback clips via `PEXELS_API_KEY`

```bash
python3 -m training.run_training \
  --sources wger,local,qevd,mmfit,fitness_aqa,free_exercise_db_photos \
  --local-dir /path/to/workoutfitness-video \
  --qevd-dir /path/to/qevd \
  --mmfit-dir /path/to/mmfit \
  --fitness-aqa-dir /path/to/fitness_aqa \
  --out-dir training/output
```

*(Pass `--include-error-clips` only if you want to disable automatic error-clip filtering for QEVD/Fitness-AQA.)*

Remote videos are downloaded into a temporary directory, converted to numeric pose curves, and deleted immediately (pass `--keep-videos` only if you want to inspect them).

Optional: set `PEXELS_API_KEY` and add `pexels` to `--sources` to fetch royalty-free fallback clips for exercises missing from `wger` / local datasets.

### 4. Offline Synthetic Demo (No Videos Required)
```bash
python3 -m training.run_training --synthetic-demo --out-dir training/output
```

### 5. Compare a User Video Against Stored Standards
Uses Sakoe-Chiba banded DTW (exact parity with Android `DtwAligner.kt`) plus `p10–p90` envelope & z-score checks:

```bash
python3 -m training.compare \
  --standard-db training/output/standards.sqlite \
  --exercise bb_back_squat \
  --video user_squat.mp4
```

You can also pass `--pose-json user_track.json` instead of `--video`.

## Android Integration

Copy generated files from `training/output/android_templates/<id>.json` into your app's `filesDir/templates/` directory (or host them on Cloudflare R2) — they conform verbatim to `ReferenceTemplate.fromJson()`.

## Tests

```bash
python3 -m unittest discover -s training -p "test_*.py" -v
```

## Notes on Dataset Licenses

- **wger API videos:** Individual Creative Commons licenses — check the `license` field in `dataset_manifest.json` / `standards.json`.
- **Kaggle `workoutfitness-video`:** CC BY-NC-SA 4.0 (non-commercial; R&D / benchmarking).
- **free-exercise-db metadata:** The Unlicense (public domain).
- **Pexels API videos:** Royalty-free commercial license.
