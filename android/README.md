# GymCoach — Android (API 36)

Production-grade native Kotlin (Jetpack Compose) app that runs on-device pose estimation, biomechanics scoring, body scanning, live CameraX guidance, and custom DTW exercise comparison locally on the phone — sending only a compact ~2–5 KB JSON summary to DeepSeek (with number-hallucination validation).

## Features
- **Gallery & Results**: import gym clips, benchmark `MediaPipe` (`Full`/`Heavy`, GPU/CPU, 2D + 3D world landmarks) vs. `RTMPose-s` ONNX (NNAPI/CPU), 10 core exercises with JSON threshold overrides, required/optional joints with honest `not_measured` reporting, skeleton alignment scrubber, and DeepSeek coach + `CoachValidator`.
- **One-Time Body Scan**: Full-body (5s) or Small-Room Split (Upper + Lower linked via shared torso). Enables visible-segment calibration, bone-length sanity filtering, camera yaw estimation (`±25°` warning), and femur/torso squat threshold adjustment.
- **Live Camera (CameraX)**: 30 fps skeleton with green/red required-joint indicators, yaw/framing prompts with optional `TextToSpeech` voice guidance, 1.5s auto-start recording, live rep counter, and instant post-set scoring.
- **Custom Exercises (DTW)**: create reusable templates from 1 clean reference clip (auto-picks primary joint + ROM-weighted angles) and compare user sets with Sakoe-Chiba banded DTW + body-proportion tolerance band (`±10°..±20°`).

## How the Android engine counts and scores reps

- The cleaner ignores invalid frames, off-screen points and isolated tracking jumps. It fills short internal gaps of up to about half a second. Longer gaps split the motion into separate runs while preserving video frame indices.
- The preset analyzer and live counter choose a single side for the set. For wrist exercises they favor the moving arm when both arms are well tracked. Each direction of a rep must clear the exercise's minimum travel and last at least 0.12 seconds.
- A count requires observations in at least 70% of the rep and within 0.1 seconds of the start, turn and return. Preset form feedback applies the same test to the required joints together. If only the moving joint is clear, the rep can count with a `tracking_note` and no form score. Missing optional joints affect only their dependent checks.
- A reference-based count uses accepted joint-angle cycles. Each direction must cover at least 60% of the reference range. A form comparison can examine shorter movements separately. It needs at least half the reference feature weight visible for that rep.
- Bundled bench press references use elbow bending and extension for counting, with either starting position. The comparison tracks wrist height and evaluates elbow and shoulder angles. For barbell bench, select the side view for reference range and tempo. Both barbell and dumbbell bench also support **Compare my reps**. Neither gets a full form grade.
- The main preset cue comes from the largest total weighted score loss across the set. Opposite errors such as too fast and too slow are tracked separately. The result includes the example rep number in `set.fix_first_rep` and the time interval in `reps[].start_s` and `reps[].end_s`.

## Compare my reps

Open **Analyze a video**, select the lift and camera view, then choose **Compare my reps**. The existing pose model and on-device calculations work without a custom training dataset or an API key. For a useful comparison, film at least three full reps from a fixed camera.

| Exercises | What to look for |
| --- | --- |
| Flat and incline bench, barbell or dumbbells | Side view shows projected elbow extension and bend, forearm tilt, horizontal wrist shift and changes in hip height relative to the shoulder. Front view compares elbow angles if both arms are tracked. The app cannot establish bar path or bench contact. |
| Back, front and goblet squats | Side view shows knee travel, torso angle and back outline. |
| Conventional, Romanian and trap-bar deadlifts | Side view shows hip angle, torso lean and back outline. |
| Barbell bent-over rows and T-bar rows | Compare elbow travel, torso movement and the outline at the start and turn. |
| Machine chest press | Compare projected elbow angles and timing. |
| Overhead and dumbbell shoulder presses | Compare elbow angles, wrist motion and torso lean. |
| Barbell, dumbbell, cable and hammer curls | Review upper-arm travel and torso motion. Counts follow one arm throughout the set, including alternating curls. |
| Pull-ups, lat pulldowns and push-ups | Elbow motion drives the count. Bending is the lifting phase for pulls. Push-ups also show body-line deviation when ankles are visible. |

In `rep_review`, each angle cycle must travel at least 30° in each direction. A counted rep with weak tracking can be withheld from comparisons. The engine uses the first two clearly tracked reps as a baseline and suppresses changes for metrics where those reps disagree. The two largest changes relative to the noise margins appear with rep numbers. Reports store these as `observations`, with no score or pass/fail verdict. Tap **Start**, **Turn** or **End** on a highlighted rep to inspect a frame when the decoder can retrieve it.

### Back outline

Use **MediaPipe Full or Heavy on CPU** with an unobstructed side view of the face, shoulders, hips and back. The check runs in rep review and in supported preset post-set reports. GPU and RTMPose lack this signal. Count-only and range/tempo runs skip it.

For each frame the engine samples the rear edge of the person mask at 15 points along the torso. It measures how far the middle of the outline extends from a line between the upper and lower outline, in percent of shoulder-to-hip length. It discards the mask immediately. Median values from stable windows give `back_outline_change_pct` for the bottom relative to the top, or the turn relative to the start for rows. Positive values mean outward movement. The engine also compares the same phase across reps when torso angles are within 8°. The 4% display threshold is experimental. Clothing, arms and equipment can affect the outline. This measurement cannot confirm or rule out spinal rounding and never affects the grade.

These are engineering defaults tested on synthetic pose tracks and probability masks. To evaluate real-world accuracy, compare complete and partial rep counts, start and end times, and the chosen cue against manually reviewed clips. Include short occlusions, different camera angles, clothing, torso tilt without a visible contour change, and one-arm sets. The app estimates joint positions. It cannot directly measure foot pressure, heel contact, or bar position.

## Save coaching data

1. Use **Analyze a video**, a live camera set, or a comparison in the standards library. Select the exact exercise variant and camera view. Keep one person in frame and record the complete set with a steady camera.
2. On the result, tap **Save coaching data**. Do this before closing the app. The app holds the unprocessed pose samples for the five most recent sets in memory.
3. Enter the number of complete reps you actually saw. Enter zero if there were none, or leave it blank if unsure. For alternating curls, use the arm reported by the app. Rate the form feedback separately. In notes, identify the rep or timestamp, the observed movement, and what the app missed or got wrong.
4. Tap **Choose file**. Save one JSON per set. Files contain sensitive movement data and your notes. They omit photos, video, paths and body profile measurements. No automatic upload takes place. Keep one revision per set and share only the chosen files.

The `gymcoach.coaching.v1` format separates `session.labels` from `session.engine`. Frame arrays use the COCO-17 order in `session.joints`, pixel coordinates at the given width and height, unitless confidence and optional world positions in meters. Missing numbers are null. The optional back outline is a percentage of torso length. Frame indices start at zero. Live time is relative to the first frame. Video time uses the sampling rate. These pose measurements let us retest counting and cue rules. They cannot reconstruct a missing silhouette or verify the original video visually.

From the repository root, compare a folder of saved files with Python 3.

```bash
python3 scripts/compare_coaching_data.py /path/to/coaching-files
```

The report groups by corrected exercise, view and analysis type. Positive signed error means overcounting. Missing labels and unavailable counts stay out of count-error averages. For reference comparisons the accepted angle count is reported separately from comparison windows. A repeated sample ID counts once. Separate analyses of the same clip have separate IDs, so avoid mixing reruns of a clip into your evaluation set.

## What makes full form checks available

The letters describe the bundled reference for one exercise and camera view. A supports full checks. B supports range comparison and, when reliable, tempo. C supports basic range estimates. Live preset rules and within-set comparisons are separate features.

The audit in [export_standards_slim.py](../scripts/export_standards_slim.py) requires gold multi-video evidence, at least 8 accepted reference reps, a quality score of at least 68 and weighted angular standard deviation of at most 16° for A. Additional exclusions cover mislabeled footage, mixed views and isometric holds. Every view has its own evidence. The setup screen shows what is missing or suggests another available view.

For tuning, include several sets from different sessions, including correct counts and naturally occurring errors. Keep each lift variant and view separate. Use independent, visually reviewed demonstrations for the reference set, reserve different clips for evaluation, and check cues against human annotations. Rebuild and audit the references before updating the app's asset and catalog gate map. Saving files alone does not change a grade.

## Targets & Security
- `compileSdk = 36`, `targetSdk = 36`, `minSdk = 28`, AGP `8.9.1`, Gradle `8.11.1`, JDK `17`
- `applicationId`: `com.evertrail.gymcoach` (debug installs side-by-side as `com.evertrail.gymcoach.debug`)
- `arm64-v8a` ABI filter, R8 minification & resource shrinking on release builds
- Forced edge-to-edge safe insets (`enableEdgeToEdge()` + `safeDrawingPadding()`)
- HTTPS-only network policy (`cleartextTrafficPermitted="false"`), backups disabled

## Local Build Commands
```bash
cd android
./gradlew testDebugUnitTest lintDebug assembleDebug --no-daemon
./gradlew testReleaseUnitTest assembleRelease --no-daemon
```
*(Optional, debug builds only: export `DEEPSEEK_API_KEY` or put it in `android/local.properties` to bake it into the debug `BuildConfig`. Release builds always ship with an empty key — production LLM access goes through a backend proxy, never a key in the APK.)*

## Release Signing Environment Variables
Set these locally or as GitHub Secrets for signed releases:
- `KEYSTORE_PATH` (CI secret: `ANDROID_KEYSTORE_BASE64`)
- `KEYSTORE_PASSWORD` (CI secret: `ANDROID_KEYSTORE_PASSWORD`)
- `KEY_ALIAS` (CI secret: `ANDROID_KEY_ALIAS`)
- `KEY_PASSWORD` (CI secret: `ANDROID_KEY_PASSWORD`)
- Optional (debug only): `DEEPSEEK_API_KEY`

## GitHub Actions Workflows
- [`.github/workflows/android-debug.yml`](../.github/workflows/android-debug.yml) — runs on **PRs targeting `main`** (and manual dispatch): unit tests, Android Lint, debug APK build (API 36), uploads APK & reports.
- [`.github/workflows/android-release.yml`](../.github/workflows/android-release.yml) — **manual only (`workflow_dispatch`)**: runs release unit tests, builds R8-minified APK + AAB (API 36), signs when keystore secrets are configured, uploads APK/AAB/`mapping.txt`, and optionally creates a tagged GitHub Release.
