# GymCoach

**A form-first AI coach that is also your training log.** Every set you log
can be checked by the camera; every form fault feeds your next workout.

Native Android app (Kotlin + Jetpack Compose, minSdk 28 / targetSdk 36) in
`android/`. Pose estimation runs **on-device** (MediaPipe Pose Landmarker,
with an ONNX RTMPose lab backend) — video never leaves the phone. No account
in V1: training data lives in a local Room database and moves only via
user-initiated export/import (JSON/CSV).

## What it does

- **Train** — routines and starter templates, active workout logging
  (sets, RPE, set types, rest timer, PRs), history with edit/duplicate.
- **Form check** — live guided capture and video upload with per-rep
  0–100 scoring and a single top fix per rep. Honest tiers: 10 exercises
  get full checklist scoring (Tier A), others get rep counting + basic
  checks (Tier B) or are log-only (Tier C). The 60-exercise catalog never
  claims form scoring the camera can't honestly judge.
- **Progress** — e1RM / volume / muscle-set charts, form-score trends,
  streaks, body metrics, offline calculators (1RM, %1RM, warm-up, BMI,
  TDEE, macros).
- **Your data** — export/import, no ads, no tracking, no account.

> GymCoach is a training tool, not medical advice. It does not diagnose
> injury; if something hurts, stop and consider a qualified professional.

## Build

Requires JDK 17 and the Android SDK (platform 36). From `android/`:

```
./gradlew :app:testDebugUnitTest   # unit tests
./gradlew :app:assembleDebug       # debug APK (applicationId .debug)
./gradlew :app:assembleRelease     # R8-minified release build
```

Release signing is opt-in via `local.properties` / environment
(`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`); without
them the release build is unsigned. The debug-only DeepSeek key
(`DEEPSEEK_API_KEY`) is never baked into release builds — the future LLM
coach goes through a backend proxy. See `docs/release-checklist.md`.

## Docs

- `docs/privacy-policy.md` — privacy policy draft
- `docs/play-store-listing.md` — store listing + data-safety draft
- `docs/crash-reporting-decision.md` — crash reporting decision
- `docs/release-checklist.md` — signing, versioning, Play release steps

---

# Engine: shared pose core + workout trainer

A Python package that turns a phone video into per-rep form scores and a coached 9:16 video.
It follows the workflow of the Claude workout-trainer prompt (track, calibrate, identify, find reps,
score, coach, render) but as reusable code you can call from software.

```
engine/
  schema config video pose track clean geometry angles preflight   shared core (also used by the tennis engine)
  trainer/
    calibrate.py   pixels -> cm from the person's height
    identify.py    exercise + camera view from the skeleton (override with exercise=)
    motion.py      height/speed of the tracked point, rep detection, rep phases and pauses
    metrics.py     per-frame signals and per-rep metrics in real units (cm, deg, s, m/s)
    exercises.py   presets: curl, squat, pushup, press (what to track + trainer checklist)
    scoring.py     0-100 score per rep, one fix per rep, set summary and repeated mistake
    quality.py     reliability warnings (body cut off, wrong camera angle, too few reps)
    render.py      coached 9:16 video with live dashboard and the original audio
    run.py         analyze_workout(), to_json(), command line
tests/             pytest suite with a synthetic curl and a synthetic squat (no GPU or video needed)
```

## Use it from code

```python
from engine.pose import MediaPipePose            # or RTMLibPose(device='cuda')
from engine.trainer.run import analyze_workout, to_json
from engine.trainer.render import render_coached_video

res = analyze_workout('clip.mp4', height_cm=178, backend=MediaPipePose(), exercise=None, cache_dir='cache')
print(res['summary'])                  # set score, repeated mistake, fix first
print(res['reps'][0]['items'])         # checklist result for rep 1
data = to_json(res)                    # plain dict for an API or app
render_coached_video('clip.mp4', 'coached.mp4', res['track'], res)
```

Command line: `python -m engine.trainer.run clip.mp4 --height 178 --out coached.mp4 --json report.json`

## Colab

```python
!pip -q install numpy scipy opencv-python-headless mediapipe pytest
# upload/unzip this folder to /content/tennis-engine, then:
import sys; sys.path.insert(0, '/content/tennis-engine')
!cd /content/tennis-engine && python -m pytest -q
```

For the GPU pose model: `!pip -q install rtmlib onnxruntime-gpu` and use `RTMLibPose(device='cuda')`.
The tennis modules from the ML Analysis Engine build spec (strokes, traits, baseline, score, coach,
pipeline, viz) drop into `engine/` unchanged.

## Add an exercise

1. Add a checklist (list of `item(...)`) and a preset in `trainer/exercises.py`: which joint to track
   (`wri` or `sho`), whether a rep starts at the `bottom` or the `top`, minimum range in cm, and the view.
2. If the checklist needs a metric that does not exist, add it to `rep_metrics` in `metrics.py`.
3. Add a rule to `identify_exercise` (or always pass `exercise=`), then a synthetic test like `tests/synth_squat.py`.

## What is validated and what is not

- Tested on synthetic skeletons with known motion (curl and squat): calibration within 3%, rep counts,
  phase timings, metrics and the chosen fix all match the script. Rendering produces a 1080x1920 video.
- NOT yet tested on real footage or with the pose models. Expect to tune `min_conf`, `min_range_cm`,
  `min_gap_s` and the rep-edge tolerance on real clips.
- Every checklist threshold in `exercises.py` is a placeholder. Have a coach review them before trusting advice.
- Calibration uses body proportions (nose-to-ankle), so cm and m/s carry a few percent error, and
  they assume the person moves in a plane facing the camera sideways. Pass `cm_per_px` for better accuracy.
- Rounded back, bar path and foot pressure cannot be judged from 2D keypoints and are not scored.
