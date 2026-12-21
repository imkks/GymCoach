# 02 — Product Spec, Data Model & Android Architecture

This spec combines best-in-class gym logging ergonomics (learned from Strong, Hevy, RP Hypertrophy, GymMane, and openGym) with GymCoach's existing on-device AI biomechanics engine in `android/app/src/main/java/com/evertrail/gymcoach/`.

---

## 1. Five Core Product Pillars

### Pillar 1: Zero-Friction Workout Logger
Designed for one-handed, mid-set use in a dim gym with sweaty fingers:
- **Start Empty or Start Routine:** launch today's scheduled routine or start a freestyle workout in 1 tap.
- **Persistent Minimized Session Bar:** navigate to Home, Exercise Library, Custom DTW, or Profile while a workout is active without losing the session timer or rest countdown.
- **Pre-Filled Previous Set Ghosts:** display last session's `weight × reps @ RIR` directly inline (with 1-tap fill / copy-down) so progressive overload is effortless.
- **Set Types, Unilateral L/R & Grouping:** `WARMUP`, `WORKING`, `TOP`, `BACKOFF`, `DROP`, `FAILURE`, `REST_PAUSE`, `CLUSTER`, plus **Supersets / Giant Sets** (shared group ID + smart rest timer firing only after the final exercise in the group). Supports **per-side `leftReps` / `rightReps`** (with `halfLogged` state; `min(L, R)` governs progression) and **paired dumbbell `2×` tonnage**.
- **RPE / RIR Picker & Sticky Notes:** fast single-tap RIR (`0–4+`) or RPE (`6–10`) selector (driving RPE-adjusted e1RM lookup with Epley fallback) and persistent per-exercise notes (e.g., *"Pin height 4, belt on top set"*).
- **Mid-Workout Swap (Slot-Safe):** swap an occupied machine/rack mid-session while preserving `swappedFromExerciseId` and `routineSlotIndex` so the saved routine stays clean.
- **Multi-Gym Equipment Profiles (`GymPlace`) & Exact Plate Calculator:** per-location bar weight, equipment set, plate inventory, and owned dumbbells feeding a **quarter-unit (`Q = 4`) greedy-then-DP plate solver** for zero float drift even on uneven home-gym inventories.
- **Smart Auto-Warmup Ramp:** generates compound/isolation warm-up rungs snapped **down** to loadable `GymPlace` plates/dumbbells with relative `%` / bare-bar tags so warm-ups **auto-reramp** whenever working weight changes.
- **3-Channel Foreground Rest Timer:** persists `restEndsAtEpochMs` / `restFrozenRemainingSec` across app kill; offers `rest_loud` (`USAGE_ALARM` + `fullScreenIntent`), `rest_quiet`, and `rest_vibrate` channels + headphone awareness + `-15s / +15s / Skip` controls.
- **Live PR Detection:** instant badges for `Weight PR`, `Rep PR`, `Volume PR`, `e1RM PR`, and GymCoach's signature **`Form Score PR`**.
- **1-Tap Form Check on Any Set:** every logged set offers a camera button to launch `LiveCaptureScreen` or analyze a gallery clip via `VideoBenchmarkRunner`, linking the resulting `FormAnalysis` (score, rep tempos, `velocityLossPct`, `scoreTrendDelta`, `TrainingStyle`, `AnalysisQuality`, top fix, verified AI cues) directly to that `WorkoutSet`.

### Pillar 2: Exercise Library & Interactive Muscle Map
- **800+ Offline Seed Exercises:** imported once at first launch from bundled JSON matching the `yuhonas/free-exercise-db` schema (`id`, `name`, `force`, `level`, `mechanic`, `equipment`, `primaryMuscles`, `secondaryMuscles`, `category`, `instructions`).
- **Biomechanical Preset Mapping:** each exercise maps optionally to either:
  - A built-in preset in `Exercises.kt` (currently 10 lifts: `squat`, `squat_front`, `deadlift`, `curl`, `pushup`, `press`, `row`, `pullup`, `lunge`, `lateral_raise` — expandable to 25+), **OR**
  - A user-created Custom DTW `ReferenceTemplate` (`TemplateExtractor` / `DtwAligner`), **OR**
  - Logging-only (with option to *"Create DTW Template"* in 1 tap).
- **Fast Search & Faceted Filters:** fuzzy search + instant filter chips for Muscle Group, Equipment (barbell, dumbbell, cable, machine, bodyweight), Mechanic (`compound`/`isolation`), and Location Profile (`Commercial Gym`, `Home Dumbbells`, `Bodyweight`).
- **Interactive Front/Back Muscle Map:** SVG/Compose `Canvas` body map colored by weekly effective sets, recovery status (ready / recovering / fatigued), and neglected muscle groups. Tapping any muscle filters the exercise library or starts a quick targeted session.

### Pillar 3: Routines, Mesocycles & Form-Gated Progressive Overload
- **Reusable Routines & Weekly Splits:** PPL, Upper/Lower, Full Body, or custom splits with drag-to-reorder exercises, default set counts, target rep ranges, target RIR, and per-exercise rest timers.
- **Multi-Week Mesocycle Blocks & Auto-Deload Cycle:** configurable `4..12 week` cadence (with 1-tap shift/skip) plus **reactive auto-trigger** comparing 14d vs. prior-14d e1RM, readiness check-in (`sleep`, `energy`), and multi-session `scoreTrendDelta` / `velocityLossPct` decline (min 3-week cooldown). Deload weeks cut work sets to `60%` and mark sessions `isDeload` / `noProg` so progression isn't penalized.
- **Exponential Half-Life + ACWR Muscle Fatigue Model:** measures effective hard sets (capped 12/session, secondary `0.4×`, RIR floor `0.3`), scaled by `ACWR = clamp(acute7d / max(chronic28dWeeklyAvg, 4.0), 0.5, 2.0)`, decaying with muscle-specific half-lives (`24h` / `30h` / `48h`) and amplified when `velocityLossPct` / `scoreTrendDelta` show high fatigue.
- **Pure History-Derived Progression Rules (per exercise, auditable `why`):** no mutable drift-prone counters; grid-aware `addStep` stepping; honours `noProg` and warm-up exclusion:
  1. **Double / Triple / Steady Progression:** climb reps (and sets for triple) through range → add smallest load increment (`+2.5 kg` / `+5 lb`).
  2. **Linear / Greyskull LP / 5-3-1 Wave:** structured strength progression with configurable RPE ceiling (`7.0..9.5`).
  3. **RPE / RIR Target:** adjust load based on delta between achieved and target RIR.
  4. **Form-Gated Progression (GymCoach Signature Overlay):**
     ```text
     IF (reps >= targetMax AND rir <= targetRir):
         IF (linkedFormScore == null OR linkedFormScore >= 80):
             -> Suggest +load increment (grid-aware step)
         ELSE IF (linkedFormScore in 65..79):
             -> Hold load, surface top biomechanics cue
         ELSE (linkedFormScore < 65):
             -> Hold or -5% load, prescribe tempo/pause drill
     ```
- **Velocity-Loss RIR Assist:** calibrate the already-computed `SetSummary.velocityLossPct` (`MetricsAndScoring.kt`) per lift to flag true proximity to failure and validate subjective RIR logging.

### Pillar 4: Analytics, Body Tracking & Grounded AI Coach
- **Strength & Form Dual-Axis Charts:** estimated 1RM (Epley/Brzycki, rep-range selectable) overlaid with **Average Form Score** so athletes see whether strength gains are clean or getting sloppy.
- **Volume Landmarks per Muscle:** weekly hard sets plotted against configurable MEV / MAV / MRV bands.
- **Consistency & Records:** workout streak, heatmap calendar, shareable workout/monthly summary cards.
- **Body Tracking & Structural Balance:** weight (with 7-day rolling trend), tape measurements, privacy-first local progress photos, plus **Structural Balance Ratios** (push/pull, quad/posterior using stamped `WorkoutSession.bodyweightKg`) contextualized by calibrated `BodyProfile` (`thigh/torso`, `shoulderWidth/torso`).
- **5-Task Verified AI Coach (Allowlist Payload + Consent Parity + Flat JSON Schema):**
  1. **Per-Set Form Coach (live today):** ~2–5 KB JSON of rep metrics, checklist items, `velocity_loss_pct`, `score_trend_delta`, `not_measured` reasons, and anatomy adjustments → structured `Fix / Cue / Drill / Evidence`.
  2. **Mid-Workout `adapt`:** compact active-session numeric state (`todayForCoach`) + live form/velocity signals → up to 6 bounded mutations (`swap`, `sets`, `reps`, `weight`, `add`, `skip`, `move`, `rest`) that **never** mutate logged sets or the saved routine and run a **stale check** before apply.
  3. **Post-Workout Session Debrief:** compact summary of sets, volume vs. last session, PRs, RIR, and linked form scores → session wrap-up + `highlights` / `watch` / `nextTime`.
  4. **Weekly Block Review:** 7-day effective hard sets, fatigue/readiness, PR trends, previously declined suggestions, and form-score drift → validated change-set with `before` read directly from Room state.
  5. **Ask / Plan Builder (+ Offline Copy-for-AI Bridge):** free-form Q&A or routine creation via multi-provider BYOK / Pro proxy (with 1 error-feedback repair round), plus a **zero-API offline Copy-for-AI / Paste-Plan bridge** resolved through the fuzzy matcher.
- **Consent Screen Guarantee:** generated from the exact same `CoachDataCategory` manifest used by `CoachPayloadBuilder` — impossible for UI promises to drift from outbound payloads.

### Pillar 5: Offline-First Storage & Data Portability
- **100% Local-First Room (SQLite) DB:** instant startup, works in basement gyms with zero signal, zero mandatory cloud account.
- **Privacy Guarantee:** raw workout videos **never leave the phone** and body scans store bone-length ratios only. Only compact anonymized numeric JSON (~2–5 KB) is sent to the configured LLM provider when the user explicitly requests AI coaching.
- **Full Backup & Restore:** single `.zip` or `.json` export/import covering all workouts, routines, `GymPlace` profiles, custom exercises, DTW templates, body metrics, and `BodyProfile`.
- **CSV Export & 15+ Format Market Importers:** fuzzy exercise matcher (synonym expansion + modifier stripping + equipment/muscle hints) paired with a declarative column-mapping table supporting **Hevy, Strong, FitNotes, Lyfta, JEFIT, Fitbod, StrongLifts, Liftosaur, openGym**, and generic CSVs.
- **Android Health Connect (Phase 3):** read body weight / sleep & write completed strength sessions (calories/duration).

---

## 2. Room Database Schema (Entity-Relationship Diagram)

```mermaid
erDiagram
    EXERCISE ||--o{ ROUTINE_EXERCISE : included_in
    EXERCISE ||--o{ WORKOUT_EXERCISE : logged_as
    EXERCISE ||--o{ PERSONAL_RECORD : achieves
    EXERCISE }o--o| REFERENCE_TEMPLATE : uses_dtw

    ROUTINE ||--o{ ROUTINE_EXERCISE : contains
    ROUTINE ||--o{ WORKOUT_SESSION : instantiates
    GYM_PLACE ||--o{ WORKOUT_SESSION : hosts

    WORKOUT_SESSION ||--o{ WORKOUT_EXERCISE : contains
    WORKOUT_EXERCISE ||--o{ WORKOUT_SET : logs
    WORKOUT_SET ||--o| FORM_ANALYSIS : attaches
    BODY_PROFILE ||--o{ FORM_ANALYSIS : calibrates

    GYM_PLACE {
        string id PK
        string name
        float barWeightKg
        string equipmentJson
        string platesJson "weight->pairCount"
        string dumbbellsJson "sorted owned weights"
        boolean isDefault
    }

    EXERCISE {
        string id PK
        string name
        string primaryMuscle
        string secondaryMusclesJson
        string equipment
        string mechanic
        string force
        string level
        string instructionsJson
        string posePresetKey "nullable (links to Exercises.kt)"
        string referenceTemplateId FK "nullable"
        boolean isCustom
        string stickyNote
    }

    ROUTINE {
        string id PK
        string name
        string splitDay
        int orderIndex
        string mesocycleId "nullable"
        long createdAt
    }

    ROUTINE_EXERCISE {
        string id PK
        string routineId FK
        string exerciseId FK
        int orderIndex
        string supersetGroupId "nullable"
        int targetSets
        int targetRepMin
        int targetRepMax
        float targetRir
        int restSeconds
        string progressionRule "DOUBLE|LINEAR|RIR|FORM_GATED"
    }

    WORKOUT_SESSION {
        string id PK
        string routineId FK "nullable"
        string gymPlaceId FK "nullable"
        string name
        long startedAt
        long finishedAt "nullable"
        float bodyweightKg "stamped for balance/BW math"
        boolean isDeload
        boolean noProg "excluded from progression"
        int sleepScore "nullable"
        int energyScore "nullable"
        string notes
        int sessionRpe "nullable"
        float totalVolumeKg
        string aiReviewJson "nullable"
    }

    WORKOUT_EXERCISE {
        string id PK
        string sessionId FK
        string exerciseId FK
        int orderIndex
        string supersetGroupId "nullable"
        string swappedFromExerciseId "nullable, keeps slot"
        int routineSlotIndex "nullable"
        boolean isUnilateral
        boolean isPairedDumbbell
        string notes
    }

    WORKOUT_SET {
        string id PK
        string workoutExerciseId FK
        int setIndex
        string setType "WARMUP|WORKING|TOP|BACKOFF|DROP|FAILURE|REST_PAUSE"
        float weightKg
        int reps
        int leftReps "nullable, unilateral"
        int rightReps "nullable, unilateral"
        int warmupPct "nullable, auto-reramp"
        boolean isBareBar
        int durationSec "nullable"
        float rir "nullable"
        float rpe "nullable"
        boolean completed
        long completedAt "nullable"
        string formAnalysisId FK "nullable"
        boolean isPr
    }

    FORM_ANALYSIS {
        string id PK
        string source "LIVE|VIDEO"
        string exerciseKey
        string trainingStyle "CONTROLLED|BALANCED|EXPLOSIVE"
        string analysisQuality "FAST|BALANCED|HIGH"
        string angleMode "2D|3D"
        int setScore
        int repCount
        float avgLiftS
        float avgLowerS
        float peakSpeedMs "nullable"
        float velocityLossPct "nullable"
        int scoreTrendDelta "nullable"
        float yawErrorDeg "nullable"
        string topFix
        string reportJson "~2-5 KB"
        string coachResponseJson "nullable"
        boolean bodyProfileUsed
        long createdAt
    }

    PERSONAL_RECORD {
        string id PK
        string exerciseId FK
        string workoutSetId FK
        string kind "WEIGHT|REP|VOLUME|E1RM|FORM_SCORE"
        float value
        long achievedAt
    }

    BODY_METRIC {
        string id PK
        long recordedAt
        string metricType "WEIGHT|WAIST|CHEST|ARM|THIGH|HIP"
        float value
        string unit "kg|cm"
        string photoPath "nullable, local only"
    }

    BODY_PROFILE {
        string id PK
        float heightCm
        float torsoCm
        float thighCm
        float shinCm
        float upperArmCm
        float forearmCm
        float shoulderWidthCm
        string scanMethod "full|split"
        long scannedAt
    }

    REFERENCE_TEMPLATE {
        string id PK
        string name
        string cameraView "side|front"
        string primaryJoint
        float toleranceDeg
        string templateJson
        long createdAt
    }
```

---

## 3. Android Architecture (Clean MVVM + UDF)

Build directly on the existing Kotlin + Jetpack Compose (`compileSdk 36`, `minSdk 28`) codebase without rewriting working ML/biomechanics modules:

```text
android/app/src/main/java/com/evertrail/gymcoach/
├── data/
│   ├── db/            Room database, DAOs, TypeConverters, migrations, seed importer
│   ├── repo/          WorkoutRepository, ExerciseRepository, FormAnalysisRepository,
│   │                  BodyRepository, BackupRepository (ZIP/JSON/CSV + Hevy/Strong importers)
│   └── service/       RestTimerService (ForegroundService + notification controls)
├── domain/
│   ├── equipment/     PlateSolver (Q=4 greedy+DP), WarmupRampEngine
│   ├── progression/   ProgressionEngine (pure history-derived + Form/VBT gate + addStep)
│   ├── recovery/      MuscleFatigueEngine (half-life + ACWR), DeloadEngine, StructuralBalanceEngine
│   ├── analytics/     E1rmCalculator (RPE table + Epley), VolumeLandmarkCalculator, PrDetector, VelocityRirEstimator
│   ├── importer/      ExerciseFuzzyMatcher, MultiFormatCsvImporter (15+ apps)
│   └── coach/         SessionAdaptManager (stale checks), SessionSummaryBuilder, WeeklyReviewBuilder
├── pose/              (existing) MediaPipePoseBackend, RtmPoseOnnxBackend
├── trainer/           (existing) CleaningAndAngles, CalibrateAndIdentify, Motion, MetricsAndScoring, Exercises, Schema
├── profile/           (existing) BodyScanProcessor, BodyProfile (migrate persistence -> Room)
├── reference/         (existing) TemplateExtractor, DtwAligner, ReferenceTemplate (migrate -> Room)
├── capture/           (existing) LiveCaptureScreen, LiveBodyScanScreen, LiveRepTracker, PreflightEvaluator
├── video/             (existing) VideoBenchmarkRunner (+ WorkManager wrapper for long videos)
├── llm/               (existing) LlmCoachClient (multi-provider + repair round), CoachValidator
│                      + CoachPayloadBuilder, CoachConsentManifest, AdaptValidator
└── ui/
    ├── theme/         (existing) GymCoachTheme ("Athletic Precision" DESIGN.md tokens)
    ├── components/    (existing) GymCard, ScoreRing, GymBottomNavBar + new SetRow, PlateCalcSheet, MuscleMap
    ├── navigation/    Navigation Compose NavHost + persistent ActiveWorkoutBar
    └── screens/
        ├── home/      Today's plan, streak, quick-start, muscle readiness, recent form checks
        ├── train/     Routines, WorkoutLogger, ExercisePicker, PlateCalculator
        ├── coach/     Live Capture, Video Form Check, Set Analysis, Custom DTW Studio
        ├── progress/  e1RM + Form Score charts, Muscle Volume Map, PRs, Body Measurements
        └── profile/   Body Scan, Engine Lab (pose/GPU/benchmarks/JSON overrides), Backups/Imports
```

### Updated Bottom Navigation (5-Tab Athletic Shell)
| Tab | Purpose | Key Actions |
| :--- | :--- | :--- |
| **Home** | Daily command center | Today's scheduled routine, readiness muscle pill, streak, Quick Form Check |
| **Train** | Routines & Logger | Split builder, Active Workout (minimized bar when away), Exercise Library |
| **Coach** | AI Biomechanics Hub | Live Guided Capture, Analyze Video, Custom Exercises (DTW) |
| **Progress** | Analytics & Body | e1RM vs. Form Score graphs, Muscle Volume Map, PRs, Weight & Measurements |
| **Profile** | Settings & Engine Lab | Body Scan, Pose Engine/GPU/Benchmarks, DeepSeek Key, Backup & CSV Import |

---

## 4. Explicit Non-Goals (Scope Discipline for v1)

Keep the product sharp and fast — avoid the bloat that slows down other fitness apps:
- **No social feed / follower graph** (private local-first training tool first).
- **No full calorie / barcode food database** (body weight + simple protein/sleep check-in notes only).
- **No mandatory account sign-up or cloud video upload** (raw video always stays on-device).
- **No unvalidated LLM advice** (every number cited by AI Coach passes `CoachValidator`).
