# Gym form coach engine

Film one set, get: rep count, a 0-100 score per rep, what you did wrong with real numbers, the mistake that
repeats across the set, and a coached 9:16 video. Every exercise has its own parameters.

```
engine/
  schema config video pose track clean geometry angles preflight    shared core (the tennis engine uses the same files)
  trainer/
    calibrate.py   pixels -> cm from your height (works hinged, hanging or in a plank, not only standing)
    identify.py    exercise + camera view from the skeleton (override with exercise=)
    motion.py      tracked-point height/speed, rep detection, phases, pauses (rep edges found from speed)
    metrics.py     per-frame signals and per-rep metrics in real units (cm, deg, s, m/s)
    exercises.py   10 presets + with_overrides(): what to track and the checklist per exercise
    scoring.py     score per rep, one fix per rep, set summary, repeated mistake
    quality.py     reliability warnings (body cut off, wrong camera angle, too few reps)
    llm.py         optional Claude write-up; every number it quotes is checked against the report
    render.py      coached 9:16 video with live dashboard and the original audio
    run.py         analyze_workout(), to_json(), command line
app.py             Gradio upload page
tests/             76 tests, scripted skeletons for most exercises (no GPU or real video needed)
```

## Catalog, tiers and presets

`engine/trainer/catalog.py` holds the 60-exercise catalog (id, aliases, muscles, equipment, difficulty, movement
pattern, logging type, tier, preset key, camera view, cues, common mistakes, alternatives, default rest, increment,
validation status). `reference/` has `catalog.json`, `presets.json` and `exercise_reference.md`, all generated from the
code (`python -m engine.trainer.reference reference/`).

- **Tier A** (10 exercises): full checklist, presets in `exercises.py`.
- **Tier B** (36 exercises, 31 presets): rep counting + 2-4 basic checks, starter configs in `exercises_b.py`.
  New engine features for them: `signal` (`height`, `wrist_sep` for fly-type moves, `wrist_reach` for face pulls) and
  `kind: 'hold'` for timed holds (plank).
- **Tier C** (14 exercises): log only, no preset (`preset_key` is null).
- Only Tier A exercises are identified automatically. For B, pick the exercise from the catalog (`exercise=<preset key>`).

## Exercises and what is judged (Tier A)

| key | film from | tracked point | what the checklist judges |
|---|---|---|---|
| curl | side | wrist | full extension, full curl, elbow pinned, no torso swing, shoulder down, lift time, squeeze, lowering time |
| squat | side | shoulder | depth, torso angle, knee bend, controlled descent, ascent time |
| squat_front | front | shoulder | knees tracking over feet (valgus), level hips, level shoulders, depth, descent |
| pushup | side | shoulder | chest depth, lockout, straight body line, descent, press time |
| press | side | wrist | lockout, start position, no leaning back, legs still, press and lowering time |
| deadlift (also RDL) | side | wrist (bar) | lockout, hips and chest rising together, straight arms, bar close to the legs, lift and lowering time |
| row | side | wrist | hinge angle held, no heaving, full stretch, elbow pulled back, squeeze, lowering |
| pullup | side | shoulder | full hang, chin over the bar, no kipping, body still, pull and lowering time |
| lunge (stationary) | side | hip | depth, upright torso, steady, descent, ascent |
| lateral_raise | front | wrist | raise to shoulder height, nearly straight arms, no shrug, no swing, raise and lowering time |

## Your own parameters per exercise

Every threshold lives in `trainer/exercises.py`. Override any of them without editing code, from a dict or a JSON file:

```json
{"curl": {"min_range_cm": 12, "items": {"no_swing": {"good": 3, "bad": 10}, "lower_time": {"weight": 2.0}}},
 "squat": {"items": {"depth": {"good": 3, "bad": -5}}}}
```

`analyze_workout(video, 178, backend, overrides='mine.json')`, `--overrides mine.json` on the command line,
or the Advanced box in the app. Item fields: `good`, `bad` (or `range`), `weight`, `fix`. Preset fields: `min_range_cm`,
`min_gap_s`, `joint`, `start` (bottom, top or auto), `view`.
New exercise: add an `item(...)` list and a preset, add a metric to `metrics.py` if needed, add a rule in `identify.py`,
and a synthetic test like the ones in `tests/synth_fk.py`.

## Run it

Colab:
```python
!pip -q install numpy scipy opencv-python-headless "mediapipe==0.10.21" gradio anthropic pytest
# unzip this folder to /content/tennis-engine
import sys; sys.path.insert(0, '/content/tennis-engine')
!cd /content/tennis-engine && python -m pytest -q          # should pass before anything else
from app import build_ui
build_ui().launch(share=True, debug=True)                  # upload page with a public link
```
Code:
```python
from engine.pose import MediaPipePose            # or RTMLibPose(device='cuda') after: pip install rtmlib onnxruntime-gpu
from engine.trainer.run import analyze_workout, to_json
from engine.trainer.render import render_coached_video
res = analyze_workout('clip.mp4', 178, MediaPipePose(), cache_dir='cache')
render_coached_video('clip.mp4', 'coached.mp4', res['track'], res)
```
Command line: `python -m engine.trainer.run clip.mp4 --height 178 --out coached.mp4 --json report.json [--coach]`

Filming: phone propped up and still, whole body in frame head to feet, side view (front view for lateral raise and
squat_front), start the clip in the set-up position, 30-60 fps, good light.

## What is validated and what is not

- Tier A: 9 of 10 presets are tested on scripted skeletons with known motion (all except the overhead press, which is only structurally checked): identification, rep counts, timings, the metrics
  and the fix chosen match the script (23 tests). The renderer was checked visually. MediaPipe 0.10.21 loads and runs.
- NOT tested on real footage or on real people yet, so detection quality, calibration accuracy and every threshold are
  unproven. Expect to tune `min_conf`, `min_range_cm`, `min_gap_s` per exercise on real clips.
- Every checklist threshold is a placeholder for a coach to review.
- Calibration uses body proportions (a few percent error; more if the camera is not square to you).
- 2D keypoints cannot judge a rounded back, bar path or foot pressure. Heavy loads or loose clothing hiding joints, several
  people in frame, and walking lunges are not handled. Bench press is not included.
- Exercise identification is rule based and can be wrong: confirm or pick the exercise in the app.
- The Claude report and the MediaPipe Tasks fallback (newer mediapipe) were not run against the live services here.

## Tier B validation status (read this)

Starter configs. Every one is checked structurally (metrics exist, thresholds ordered, fix texts format, 2-4 items).
Behaviour is tested on scripted motion for: goblet/front squat, Bulgarian split squat, trap-bar deadlift, single-arm and
T-bar row, cable lateral raise, curl variants, cable fly, face pull, plank and hanging leg raise. The rest (bench, hip
thrust, bridge, kickback, calf raise, good morning, hyperextension, lat pulldown, straight-arm pulldown, DB press, rear-delt fly, shrug,
pushdown, overhead extension, skull crusher, dips, crunch, cable crunch) have not been run on any motion yet. Small-range
moves (calf raise, shrug, crunch) need a steady phone and good light. Promote a preset to Tier A only with a coach-validated
checklist and real test clips.
