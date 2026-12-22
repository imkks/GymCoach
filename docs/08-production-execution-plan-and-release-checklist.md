# 08 — Production Execution Plan & Release Checklist

This document turns the gap audit ([06-feature-gap-audit-gymmane-opengym.md](file:///Users/krish/Developer/tennis-engine/docs/06-feature-gap-audit-gymmane-opengym.md)) and architecture blueprint ([07-production-app-arrangement-and-ia.md](file:///Users/krish/Developer/tennis-engine/docs/07-production-app-arrangement-and-ia.md)) into a sequenced **M0 → M6** engineering roadmap, legal/security checklist, and Play Store release gate.

---

## 1. Milestone Dependency Graph

```mermaid
flowchart LR
    M0["M0: Foundation\n(Room, MVVM, Nav,\nModules, Bug Fixes)"] --> M1["M1: Gym-Floor\nLogger Pro"]
    M0 --> M2["M2: Planning,\nLibrary & History"]
    M1 --> M3["M3: Body, Analytics,\nCircuits & Tools"]
    M2 --> M3
    M2 --> M4["M4: AI Coach v2 &\n15+ App Importers"]
    M3 --> M4
    M1 --> M5["M5: Health Connect,\nWidgets, NFC & DTW"]
    M3 --> M5
    M4 --> M6["M6: Hardening,\nMedia Licensing &\nPlay Store Launch"]
    M5 --> M6
```

---

## 2. Sequenced Milestones (M0 → M6)

### M0 — Foundation, Persistence & Architecture Refactor
*Goal: Eliminate technical debt, stop main-thread JSON writes, persist Form Analyses, and establish clean module boundaries before scaling features.*

- **Deliverables:**
  - Add **Room (SQLite + WAL, `exportSchema = true`)**, **DataStore**, **EncryptedSharedPreferences**, **Navigation Compose** (typed routes), and **Lifecycle ViewModel** dependencies to [android/app/build.gradle.kts](file:///Users/krish/Developer/tennis-engine/android/app/build.gradle.kts).
  - Create `GymCoachDatabase` (entities + DAOs) and `LegacyJsonMigrator` (atomic migration from `gymcoach_tracker_v1.json` + `BodyProfileStore` + `ReferenceTemplateStore`, keeping `.bak`).
  - Persist full `FormAnalysis` reports in `form_analyses` so opening any past workout's analyzed set always works across restarts.
  - Break up [MainActivity.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/MainActivity.kt) (~895 → ~80 lines) and split [TrainingEngines.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/tracker/TrainingEngines.kt) into pure `domain/*` packages.
  - Implement `core/modules/ModuleRegistry.kt` (`Settings → Modules` + 3 presets) and `core/units/UnitConverter.kt` (`kg`/`lb`, `cm`/`in`, per-exercise unit override).
  - Extract user-facing strings to `res/values/strings.xml` and add **Light / Dark / AMOLED** theme tokens in `core/designsystem/`.
  - Fix immediate bugs:
    - Real date parsing in `MultiFormatCsvImporter`.
    - Move BYOK API keys out of plain memory / `BuildConfig` into per-provider `EncryptedSharedPreferences`.
    - Separate `Engine Lab` out of top-level Profile scroll into `Profile → Engine Lab & Diagnostics`.
- **Test Gates & Exit Criteria:**
  - `MigrationTestHelper` verifies legacy JSON → Room v1 with 0 lost workouts, sets, profiles, or DTW templates.
  - StrictMode (`detectDiskWrites()` / `detectDiskReads()`) reports **0 main-thread disk IO** during active logging.
  - Existing `TrainerUnitTest` + `TrainingEnginesTest` remain 100% green.

---

### M1 — Gym-Floor Logger Pro
*Goal: Make GymCoach genuinely faster and more pleasant than Strong or Hevy inside a dim, loud gym.*

- **Deliverables:**
  - Break [TrainScreen.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/ui/screens/TrainScreen.kt) into `ActiveWorkoutScreen` + `FocusViewScreen` + sheets backed by `ActiveWorkoutViewModel`.
  - Add **swipe-to-delete (w/ Undo)** and **swipe-to-copy** on set rows, plus **per-set notes** and **live session volume progress bar**.
  - Add missing set modes: **Cluster**, **Pyramid**, **Timed/Isometric holds**, **Assisted bodyweight (`BW − assist`)**, and **Cardio** (time, distance, speed, incline, kcal).
  - Upgrade **smart superset flow**: auto-advance A1 → A2 → A1, optional `sgGap`, fire rest timer only after final exercise in group.
  - Upgrade rest & session UX: **WakeLock**, **Accidental Touch Lock**, **RestGlow visual flash**, **Start Countdown**, **Pause/Resume workout**, **Forgotten-Workout overnight guard**, **Weight typo guard**, and **Post-workout "Update routine template?"** prompt.
  - Upgrade [RestTimerService.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/tracker/RestTimerService.kt) with **headphone-aware routing**, **custom rest sounds**, **`SCHEDULE_EXACT_ALARM` fallback**, and optional **TTS `VoiceCoach`**.
  - Build full **`GymPlacesScreen`** editor: plate pair counts, owned dumbbells, multi-bar defaults (Olympic/Women's/EZ/Trap/Smith), and custom per-machine weight stacks.
  - Add **planned backup exercises** per routine slot for 1-tap machine-taken swaps.
- **Test Gates & Exit Criteria:**
  - Complete a 6-exercise workout (with supersets, timed hold, warmup ramp, plate calc, linked live Form Check, and screen-off rest timer) with **≤ 2 taps per logged set** and zero lost state across `adb shell am force-stop`.
  - Unit tests cover `PlateSolver` with multi-bar defaults, machine stacks, and uneven home-gym inventories.

---

### M2 — Planning, Library, History & Full Progression Engine
*Goal: Replace flat lists with a world-class training planner, searchable library, editable history, and complete 12-policy Form-Gated progression.*

- **Deliverables:**
  - Build **`ExerciseLibraryScreen`** (fuzzy search, muscle/equipment/mechanic/level filters, Favorites, AI-Form-Ready badge), **`ExerciseDetailScreen`** (Demo / Instructions / History / Rep-Range PRs / e1RM-vs-Form Chart), **Custom Exercise CRUD** (local photo/GIF/video w/ EXIF strip + 1-tap DTW launch), and **Merge Duplicate Exercises** tool.
  - Build **`HistoryScreen`** (searchable calendar + list, filters by muscle/routine/PR/form score) and **`WorkoutDetailScreen`** (edit past workout, delete, repeat, merge, **backfill paper workout**) with automatic PR & progression recomputation.
  - Build **`PlanScreen`**: Routine Folders, drag-to-reorder, duplicate, **mini muscle-map previews**, Starter Program Gallery (PPL, Upper/Lower, Full Body, 5×5, GZCLP, 5/3/1, PHUL).
  - Implement **`ScheduleEngine`**: toggle **Weekday Grid** (with single-day move) vs. **Rolling Rotation/Queue** (`A → B → rest → C → A`, repeats allowed) + **scheduled deload cadence** (`4..12 wks`, Shift +1 wk, Skip).
  - Implement **`ProgrammeEngine`**: 1–16 week mesocycles with weekly `%1RM`, `RPE`, deload weeks, pause/resume, and cycle bump.
  - Complete all **12 `ProgressionEngine` policies** (`off`, `linear`, `greyskull` AMRAP 2×, `double`, `steady` all-sets +1, `triple` rep→set→load, `undulating`, `density`, `ladder`, `time`, `wendler` 5/3/1, `accumulation`) + Set Schemes (`straight`, `topSet` + backoff %, `pyramid`) + RPE cap (`7.0..9.5`) — all supporting the **Form-Gated Progression Overlay**.
- **Test Gates & Exit Criteria:**
  - Table-driven JVM unit tests verify all 12 progression policies (including `noProg` deload exclusion, unilateral `min(L,R)`, extra backoff exclusion, and Form Score `< 65` / `65..79` / `≥ 80` gating).
  - Editing a historical set immediately updates PRs and next-session prescriptions with zero stale counters.

---

### M3 — Body Tracking, Anatomical Analytics, Circuits & Tools
*Goal: Deliver high-retention visual feedback, conditioning timers, and useful daily tools (properly module-gated).*

- **Deliverables:**
  - Replace rectangle `MuscleBodyCanvas` with interactive **anatomical SVG/vector `AnatomicalMuscleMap`** (male & female silhouettes, **3 modes**: Volume MEV/MAV/MRV, Recovery, Untrained, plus **tap-muscle-to-generate-session**).
  - Add **Muscle Volume Goals**, **Radar Chart**, **Rep-Range PR Matrix** (1/3/5/8/10/12RM + Best Form @ Weight), **Strength Levels** (`% BW`, DOTS/Wilks), **expanded Structural Balance** (Poliquin, Thibaudeau, ATG + `BodyProfile` adjustment), **52-week heatmap**, and **lifetime totals**.
  - Build **Body module**: weigh-in log + 7d EMA trend + goal weight + weekly rate band, **12 Body Tape Measurements** (sided L/R + custom metrics), and **local Progress Photos** timeline + Before/After compare slider.
  - Build **`CircuitPlayerScreen`** (Circuit, AMRAP, drift-free EMOM, Tabata/Intervals, 10-level Run/Walk ladder).
  - Build **`ToolsScreen`** (12 calculators: `1RM`, `Plate`, `Warmup`, `RPE`, `DOTS`, `Wilks`, `BMI`, `Navy BF%`, `FFMI`, `TDEE`, `Protein`, `Water`).
  - Build **Motivation module**: rest-day-safe **Streaks**, **Monthly Challenges**, **Medals** (+ Form Mastery medals), **Monthly Recap Story & Year-in-Review ("Wrapped")**, **Shareable Workout Image Card & Transparent Sticker**, and **Smart Training/Weigh-in Reminders**.
- **Test Gates & Exit Criteria:**
  - Unit tests cover `CircuitClockEngine` across simulated 3-minute screen-lock jumps (0 drift), `StreakEngine` on rest/deload days, and all 12 `FitnessCalculators`.
  - Switching `BODY_METRICS`, `CIRCUITS`, `TOOLS_CALCULATORS`, or `MOTIVATION_RECAPS` OFF cleanly hides every surface and leaves Room data intact.

---

### M4 — AI Coach v2 & Universal Data Portability
*Goal: Upgrade the AI Coach into a reliable, streaming, multi-provider training partner and make migration from any competitor effortless.*

- **Deliverables:**
  - Build native **`LlmProviderAdapter`s** (Anthropic `x-api-key`, OpenAI, Gemini, DeepSeek, OpenRouter PKCE, OpenAI-Compat / **LAN Ollama auto-discovery**).
  - Add **SSE streaming**, **flat JSON Schema fallback ladder** (`json_schema → json_object → plain`), **`max_completion_tokens` fallback** for reasoning models, and **1-round repair** with verbatim validation errors.
  - Build **`CoachIntakeScreen`** + **`CoachChatScreen`** with **`PlanActionValidator`** (20 closed validated routine/programme mutations), `plan-hash` stale check, Room-read `before` values, previously-declined memory, and 1-tap **`AI_COACH_SNAPSHOTS` Undo**.
  - Upgrade **Consent UX**: granular `records` / `measurements` / `health` switches, re-prompt automatically whenever provider or host changes.
  - Expand **Offline Copy-for-AI / Paste-Plan Bridge** to parse multi-day splits and progression hints.
  - Upgrade **Importers & Backups**: declarative importers for **15+ apps** (Hevy CSV + **Hevy Pro API**, Strong, FitNotes 1/2, Liftosaur CSV/JSON, Liftoff JSON, StrongLifts 5×5, Fitbod, JEFIT, Lyfta, Anneal, Gravl, GymMane, openGym, Apple Health weight) with **Check-and-Choose** exercise mapping UI that saves learned aliases; **Full ZIP Backup**, **Scheduled Auto-Backup**, optional **WebDAV backup**, **Full CSV Export**, and optional **`.fit` / PDF export**.
- **Test Gates & Exit Criteria:**
  - Live/fixture contract tests pass on ≥ 2 cloud providers + 1 local Ollama model.
  - Importing a real 1-year Hevy/Strong CSV preserves exact timestamps, skips duplicates on re-import, populates PRs/curves/muscle map in < 3 s, and never silently drops unmatched exercises.

---

### M5 — Native Android Ecosystem & Live ML Polish
*Goal: Wire GymCoach deeply into Android devices and expand on-device biomechanics.*

- **Deliverables:**
  - **Health Connect** bidirectional sync (export completed workouts; import weigh-ins, sleep, RHR, HRV, steps, per-set heart rate).
  - **Glance Home Screen Widgets** (Today's Workout, Readiness/Streak) + **Quick Settings Tile**.
  - Optional **Geofenced Auto-Gym Switch & Arrival Nudge** (coordinates strictly on-device, never uploaded).
  - Optional **Gym Pass QR/Barcode Wallet** & **NFC Tag Quick-Start**.
  - Wrap long video analysis inside **`WorkManager`** (`VideoAnalysisWorker`) with progress notification.
  - Add **Live Camera DTW Mode** (compare custom `ReferenceTemplate` in real time during `LiveCaptureScreen`) and expand built-in biomechanical presets in [Exercises.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/trainer/Exercises.kt) from **10 → 25+ lifts**.
  - Add **Onboarding Flow + Interactive First-Run Tour**.
- **Test Gates & Exit Criteria:**
  - Analyzing a 60 s 4K clip continues seamlessly when backgrounding the app with 0 OOMs.
  - Widgets and NFC tags route directly to today's workout respecting `ModuleRegistry`.

---

### M6 — Production Hardening, Licensing & Play Store Launch
*Goal: Ship cleanly to Google Play with rock-solid stability, legal compliance, and sustainable AI economics.*

- **Deliverables:**
  - **Monetization & Key Protection:** Free tier = full offline logger, timers, analytics, local pose/BodyScan/DTW, BYOK, offline plan bridge (zero server cost). Pro tier = thin authenticated HTTPS LLM proxy (rate-limited, zero embedded secrets).
  - **Performance:** Compose **Baseline Profiles** + macrobenchmarks targeting **< 400 ms cold start** and **< 1% jank** at 120 Hz.
  - **CI & Automated Testing:** GitHub Actions running JVM domain tests, Room `MigrationTestHelper`, Compose UI smoke tests (log set, rest timer, import CSV, route nav), **R8 release build**, and **16 KB ELF alignment check** on all native `.so` libraries (`MediaPipe`, `ONNX`).
  - **Store Assets & Compliance:** Play Data Safety form (matching `CoachConsentManifest`), Privacy Policy, FGS `specialUse` justification video for `RestTimerService`, Health Connect declaration, **Exercise Media Licensing Audit** (Section 3 below).
  - **Launch Track:** Internal Testing → Closed Testing (≥ 14 days) → Open Beta → Production phased rollout (10% → 25% → 50% → 100%).
  - **Post-v1.0 Track (Phase 4+):** Wear OS companion (crown logging + wrist rest buzz + HR), optional cloud/self-hosted sync, local MCP export.

---

## 3. Production Quality, Security & Legal Checklist

### Exercise Media Licensing Audit (MANDATORY Before Public Launch)
> [!CAUTION]
> **Action Required:** Per `/tmp/openGym/README.md`, openGym's exercise stills and animations are **© Aliaksandr Makatserchyk ([Gym visual](https://gymvisual.com/))** and are **not** AGPL or public domain — commercial redistribution requires your own license.

Before uploading GymCoach to Google Play, pick **one** compliant path for the Cloudflare R2 bucket documented in [05-cloudflare-r2-media-setup.md](file:///Users/krish/Developer/tennis-engine/docs/05-cloudflare-r2-media-setup.md):
1. **Option A (Zero Cost, Public Domain):** Populate R2 media from **[yuhonas/free-exercise-db](https://github.com/yuhonas/free-exercise-db)** (**The Unlicense**) for text + stills.
2. **Option B (Commercial Quality):** Purchase a direct commercial license from **Gym visual** (or comparable stock library) covering Play Store + R2 CDN delivery.
3. **Option C (Owned Moat):** Shoot clean looping 3–5 s demo clips in-house for your top 200 lifts and host exclusively on your R2 bucket (also doubles as golden DTW `ReferenceTemplate` footage!).
4. **Code & Attribution Check:** Verify fonts (SIL OFL) and third-party notices in an in-app **Open-Source Licenses & Credits** screen. Keep GPL/AGPL notice hygiene clear with your own ownership records.

### Security & Reliability Checklist
- [ ] Zero baked LLM API keys in release APK/AAB (`BuildConfig.DEEPSEEK_API_KEY` empty on release CI).
- [ ] All BYOK keys stored in `EncryptedSharedPreferences` (Android Keystore) and excluded from backups/exports.
- [ ] `allowBackup="false"` in [AndroidManifest.xml](file:///Users/krish/Developer/tennis-engine/android/app/src/main/AndroidManifest.xml) verified (or explicit rules excluding secrets).
- [ ] EXIF metadata stripped from all saved user progress photos and custom exercise videos.
- [ ] CPU (XNNPACK) remains default pose delegate; GPU crash circuit breaker stays active.
- [ ] Release R8 rules preserve Room, Kotlin Serialization, MediaPipe, ONNX Runtime, and OkHttp models.
- [ ] All native `.so` libraries verified **16 KB page-size aligned** for Android 15/16 Play Store compliance.
- [ ] Local-only crash/diagnostic log export available inside `Profile → Engine Lab & Diagnostics`.

---

## 4. Production KPIs & Release Gates

| Category | Metric | Launch Gate (Target) |
| :--- | :--- | :--- |
| **Gym-Floor Speed** | Taps to log a completed set | **≤ 2 taps** |
| **Performance** | Cold start (median arm64 device) | **< 1.0 s** (stretch: **< 400 ms** w/ Baseline Profile) |
| **Fluidity** | 120 Hz scroll frame jank | **< 1%** |
| **IO Hygiene** | Main-thread disk writes during logging | **0** (verified via StrictMode) |
| **Stability** | Crash-free sessions (Android 11–16) | **≥ 99.5%** |
| **ML Throughput** | Live pose FPS (CPU XNNPACK, mid/flagship) | **≥ 20–30 fps** |
| **ML Memory** | OOM crashes on 60 s 4K videos | **0** |
| **Data Integrity** | Room migration & CSV import test suite | **100% pass** |
| **AI Trust** | `CoachValidator` first-pass verification rate | **≥ 95%** |
| **Product Value** | % workouts with ≥ 1 linked Form Check | Tracked locally / opt-in product goal |
| **Retention** | Day-7 / Day-30 active logging retention | Measured after Closed Beta |
