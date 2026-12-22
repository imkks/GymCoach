# Release checklist

Coordinator runs builds (`assembleRelease`, `lint`, tests); this is the
human/process checklist around them.

## Signing

- [ ] Create the upload keystore (once, by the user — never commit it):
      `keytool -genkeypair -v -keystore gymcoach-upload.jks -alias gymcoach -keyalg RSA -keysize 2048 -validity 10000`
- [ ] Back up the keystore + passwords in a password manager. Losing the
      upload key means a Play support reset; losing Play App Signing
      enrollment options is worse — enroll in **Play App Signing** at
      first upload so Google holds the app signing key.
- [ ] Provide signing via `local.properties` / env only:
      `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`
      (already wired in `android/app/build.gradle.kts`; unsigned if absent).
- [ ] Verify the release AAB/APK is signed with the upload key
      (`apksigner verify --print-certs`) and is **not** debuggable.

## Versioning

- [ ] Bump `versionCode` (strictly increasing integer) and `versionName`
      (semver) — pass `-PversionCode=N -PversionName=X.Y.Z` or update the
      defaults in `build.gradle.kts`. Play rejects reused versionCodes.
- [ ] Tag the release commit; archive `mapping.txt` + `seeds.txt` from
      the R8 output with the version (needed to read crash traces).

## Release build verification

- [ ] `assembleRelease` green; confirm R8 ran (mapping.txt exists) and
      `DEEPSEEK_API_KEY` is empty in release `BuildConfig` (no LLM key in
      the shipped artifact — grep the AAB/mapping if unsure).
- [ ] Install the **release** (minified) build on a device and smoke-test
      the reflection/JNI paths R8 can break: app launch + Room database
      open, exercise catalog load, live form check (MediaPipe), video
      upload analysis, export → wipe → import round-trip, rest timer.
- [ ] Check APK/AAB size and native libs (arm64-v8a only by design;
      confirm Play device catalog coverage is acceptable).
- [ ] `lint` green; review warnings (dependency-version and unused-
      resource warnings are intentional — see `android/app/lint.xml`).
      Note: `lint.checkReleaseBuilds = false` currently — consider
      flipping to true before first submission so release lint gates.

## Device test matrix

- [ ] Primary: Samsung Galaxy S23 (API 33–36 class, arm64).
- [ ] One mid-range device (e.g. Pixel 6a / Galaxy A-series): form
      analysis FPS + graceful degradation, 30s clip analysis time.
- [ ] One older/minimum device near minSdk 28 if available.
- [ ] Camera permission denied / revoked mid-flow; no-camera device or
      emulator (logging must still work — camera feature is optional).
- [ ] Font scaling max + TalkBack pass on Today, Train, active workout.
- [ ] Rotation / process death during active workout and during analysis.

## Play Console

- [ ] Developer account ready; app created with applicationId
      `com.evertrail.gymcoach`.
- [ ] Privacy policy hosted at a public URL (from
      `docs/privacy-policy.md`; fill `[TODO email]` and dates first).
- [ ] Listing copy + screenshots + feature graphic from
      `docs/play-store-listing.md`; health disclaimer present.
- [ ] Data-safety form submitted per the draft answers (re-verify against
      the final build — especially if crash reporting ever ships).
- [ ] Content rating questionnaire; target audience 18+; no ads declared.
- [ ] **Closed testing first**: internal track → closed track with real
      testers (Play requires a closed test period for new personal
      developer accounts before production — check current policy).
      Quality gates before production: crash-free ≥ 99.5% in beta,
      Tier-A rep-count accuracy ≥ 95% on golden clips, coach-reviewed
      form thresholds.
- [ ] Staged rollout (e.g. 10% → 50% → 100%) with Android vitals watched
      at each step; halt criteria decided in advance.

## Pre-submit sweep

- [ ] No secrets in repo or artifact (keystore, API keys, `local.properties`).
- [ ] Engine Lab / debug-only surfaces absent from release UI.
- [ ] README + docs match shipped behavior; TODO placeholders resolved.
