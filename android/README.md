# GymCoach — Android (API 36)

Production-grade native Kotlin (Jetpack Compose) app that runs on-device pose estimation, biomechanics scoring, body scanning, live CameraX guidance, and custom DTW exercise comparison locally on the phone — sending only a compact ~2–5 KB JSON summary to DeepSeek (with number-hallucination validation).

## Features
- **Gallery & Results**: import gym clips, benchmark `MediaPipe` (`Full`/`Heavy`, GPU/CPU, 2D + 3D world landmarks) vs. `RTMPose-s` ONNX (NNAPI/CPU), 10 core exercises with JSON threshold overrides, required/optional joints with honest `not_measured` reporting, skeleton alignment scrubber, and DeepSeek coach + `CoachValidator`.
- **One-Time Body Scan**: Full-body (5s) or Small-Room Split (Upper + Lower linked via shared torso). Enables visible-segment calibration, bone-length sanity filtering, camera yaw estimation (`±25°` warning), and femur/torso squat threshold adjustment.
- **Live Camera (CameraX)**: 30 fps skeleton with green/red required-joint indicators, yaw/framing prompts with optional `TextToSpeech` voice guidance, 1.5s auto-start recording, live rep counter, and instant post-set scoring.
- **Custom Exercises (DTW)**: create reusable templates from 1 clean reference clip (auto-picks primary joint + ROM-weighted angles) and compare user sets with Sakoe-Chiba banded DTW + body-proportion tolerance band (`±10°..±20°`).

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
