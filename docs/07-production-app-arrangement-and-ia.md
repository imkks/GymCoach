# 07 — Production App Arrangement, IA & Android Architecture

This document defines **how to arrange every feature, screen, module, database table, and Kotlin package** so GymCoach feels fast and effortless on the gym floor while housing the full depth of **GymMane**, **openGym**, and GymCoach's on-device AI biomechanics engine.

---

## 1. Product Arrangement Philosophy: "Calm on the Gym Floor, Deep on Demand"

Both GymMane and openGym prove a hard UX lesson: adding 40+ pro features naively destroys usability. openGym solved this with **`Settings → Modules`** and a **quiet workout screen**. GymCoach applies three structural rules:

1. **Progressive Disclosure via 5 Clean Tabs:** Every daily action takes ≤ 2 taps from the bottom bar. Advanced tools (Calculators, Gym Pass Wallet, Import/Backup, Engine Lab, AI Settings) sit cleanly one level deep instead of cluttering primary screens.
2. **Modular Feature Registry (`Modules`):** Users choose a preset during onboarding (*Just Lifting*, *Athlete*, or *Full Studio*) or toggle individual modules in `Profile → Modules`. Turning a module off **completely hides its UI, widgets, and notifications while keeping all Room data intact**.
3. **One Biomechanics Core, Zero Rewrites:** Existing pose inference (`pose/`), scoring (`trainer/`), body calibration (`profile/`), custom DTW (`reference/`), camera capture (`capture/`), and video benchmark (`video/`) stay intact under `ml/` and plug cleanly into Room and ViewModels.

---

## 2. 5-Tab Information Architecture & Complete Screen Map

```mermaid
flowchart TD
    APP["GymCoach App Shell"] --> NAV["Bottom Navigation (5 Tabs)"]
    APP --> DOCK["Persistent ActiveWorkoutDock (when session active & not on Active Workout)"]

    NAV --> T1["Tab 1: Today (Home)"]
    NAV --> T2["Tab 2: Train"]
    NAV --> T3["Tab 3: Coach (AI Biomechanics)"]
    NAV --> T4["Tab 4: Progress"]
    NAV --> T5["Tab 5: Profile"]

    T1 --> T1_CARD["Today's Scheduled Routine / Rotation Card"]
    T1 --> T1_READY["Mini Muscle Readiness Pill & Streak"]
    T1 --> T1_REC["Recent Form Checks & Coach Tip"]
    T1 --> T1_PASS["Quick Actions: Empty Workout / Check-in Pass* / Weigh-in*"]

    T2 --> T2_PLAN["Plan (Routines, Folders, Week vs Rotation, Programmes, Starters)"]
    T2 --> T2_LIB["Library (Search, Filters, Favorites, Custom + DTW)"]
    T2 --> T2_HIST["History (Calendar, Search, Backfill, Workout Detail/Edit)"]
    T2 --> T2_MAP["Tap-Muscle Quick Builder (SVG Front/Back)"]

    T2_PLAN --> AW["Overlay: Active Workout Logger (List View)"]
    AW --> FOCUS["Overlay: Focus / Card View"]
    AW --> CIRC["Overlay: Circuit / EMOM / AMRAP / Intervals Player*"]
    AW --> ADAPT["Sheet: Mid-Workout Adapt"]
    AW --> PLATE["Sheet: Plate Calc + Auto-Warmup Ramp"]
    AW --> EXDET["Screen: Exercise Detail (Demo / History / PRs / Form)"]

    T3 --> T3_LIVE["Overlay: Live Guided Capture (+ Live DTW)"]
    T3 --> T3_VID["Pick & Analyze Gym Video (WorkManager)"]
    T3 --> T3_CHAT["AI Coach Chat + Guided Intake + Plan Review*"]
    T3 --> T3_DTW["Overlay: Custom Exercise DTW Studio"]
    T3_LIVE --> SA["Overlay: Set Analysis & Verified AI Cues"]
    T3_VID --> SA

    T4 --> T4_STR["Strength & Form (Dual e1RM/Form Charts, Rep-Range PRs, Levels*, Balance)"]
    T4 --> T4_MUS["Muscles (3-Mode SVG Map: Volume / Recovery / Untrained, Radar, Deload)"]
    T4 --> T4_BODY["Body* (Weigh-ins, 7d Trend, 12 Tape Measures, Progress Photos Compare)"]
    T4 --> T4_MOT["Motivation* (Heatmap, Lifetime Totals, Medals, Monthly/Year Recap, Share Cards)"]

    T5 --> T5_BS["Overlay: One-Time Body Scan Calibration"]
    T5 --> T5_GYMS["Gym Places & Equipment (Bars, Plates, Dumbbells, Stacks, Geofence*)"]
    T5 --> T5_MOD["Modules (Presets & Feature Switches)"]
    T5 --> T5_AI["AI Providers, Encrypted Keys & Data Consent*"]
    T5 --> T5_DATA["Data, Backup & Imports (ZIP, WebDAV*, CSV, FIT*, 15+ Apps, Hevy API)"]
    T5 --> T5_TOOLS["Tools: 12 Calculators* & Gym Pass/NFC*"]
    T5 --> T5_INT["Integrations (Health Connect*, Rest Alarms, Voice Coach*, Reminders, Units, Theme)"]
    T5 --> T5_LAB["Engine Lab & Diagnostics (Pose Runtime, GPU Guard, Benchmarks, JSON Overrides)"]
```

*\*Asterisk indicates a surface gated cleanly by `Settings → Modules`.*

### Tab-by-Tab Responsibility & Surface Budget

| Tab | Primary User Job | What Lives Directly on the Tab | Tucked Inside Sub-Screens / Sheets |
| :--- | :--- | :--- | :--- |
| **Today** | Decide what to do in < 3 seconds | Today's scheduled routine (or next Rotation item / rest-day preview), streak badge, mini readiness strip, last 2 form checks, compact weigh-in / quick-start cards | Gym Pass QR modal, daily check-in sheet, recap story banner when a month/year wraps |
| **Train** | Plan, browse, log, review workouts | 4 segmented sub-tabs: **Plan** · **Library** · **History** · **Body Map**, plus active `GymPlace` selector chip and Start Empty / Deload CTAs | Active Workout Logger (full-screen), Focus View, Circuit Player, Routine Editor, Programme Builder, Plate Calculator, Swap Picker, Mid-Workout `adapt`, Workout Detail/Edit, Exercise Detail |
| **Coach** | Check lifting form & adjust training | Hero buttons: **Start Live Coaching** & **Analyze Gym Video**, Lift Selector, **AI Coach Chat** entry, **Custom DTW Studio** tile, recent persisted Form Checks | Guided Coach Intake, multi-turn Chat + Plan Proposal cards (with Undo), Offline Copy-for-AI / Paste-Plan Bridge, Set Analysis overlay |
| **Progress** | See if you are getting stronger & cleaner | 4 segmented sub-tabs: **Strength** · **Muscles** · **Body** · **Stats**, with top Auto-Deload / ACWR readiness banner when relevant | Exercise dual-axis chart modal, Structural Balance detail, Tape Measure logger, Before/After photo slider, Medal shelf, Recap/Wrapped story, Shareable Card/Sticker generator |
| **Profile** | Configure the app once and forget it | Body Profile pill, compact grouped Settings list (`Training`, `Appearance`, `Data`, `AI & Privacy`, `Advanced`) | Body Scan overlay, Gym Places full editor, Modules switches, AI provider keys & consent, 15+ App Importers & Check-and-Choose, WebDAV/ZIP backup, Health Connect, 12 Calculators, **Engine Lab** |

> [!IMPORTANT]
> **Notice the move of Engine Lab:** Today, [ProfileEngineLabScreen.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/ui/screens/ProfileEngineLabScreen.kt) puts pose runtimes, benchmark tables, JSON threshold overrides, Cloudflare R2 URLs, and raw API key fields all on the top-level Profile scroll. Moving developer/ML diagnostics into **`Profile → Engine Lab & Diagnostics`** makes Profile immediately feel like a consumer Play Store product while keeping 100% of power-user tooling 1 tap away.

---

## 3. The `Modules` System (Anti-Bloat Feature Registry)

Single source of truth: `core/modules/ModuleRegistry.kt`. Every UI surface, widget field, notification channel, and sync task checks `modules.isOn(AppModule.X)` rather than scattering boolean prefs.

**Core (always ON, cannot be disabled):** Workout Logging, Routines & Plan, History, Exercise Library, Basic Stats (volume/e1RM/heatmap), **On-Device Form Check & Body Scan**.

| Module ID | Controls What (Hidden When OFF) | Default: *Just Lifting* | Default: *Athlete* | Default: *Full Studio* |
| :--- | :--- | :---: | :---: | :---: |
| `EFFORT` | RIR / RPE column, RPE-adjusted e1RM toggle, Effort stats | ON | ON | ON |
| `PLATES_WARMUPS` | Plate calculator shortcut, per-set plate line, auto-warmup ramp | ON | ON | ON |
| `CIRCUITS` | Circuit, AMRAP, EMOM, Tabata/Intervals & Run/Walk ladder | OFF | ON | ON |
| `STRENGTH_LEVELS` | Strength Levels cards, `% BW` / DOTS / Wilks comparisons | OFF | ON | ON |
| `BODY_METRICS` | Weigh-in log & trend, 12 tape measures, local progress photos | OFF | ON | ON |
| `HEALTH_CONNECT` | Bidirectional Health Connect sync, per-set HR, vitals card | OFF | ON | ON |
| `AI_COACH` | AI Coach Chat, Intake, Mid-Workout `adapt`, Debrief, Weekly Review | OFF | ON | ON |
| `VOICE_REST_COACH` | TTS spoken rest cues & countdown prompts | OFF | OFF | ON |
| `MOTIVATION_RECAPS` | Streaks, monthly challenges, medals, monthly/yearly recaps, stickers | OFF | ON | ON |
| `TOOLS_CALCULATORS` | Standalone 12-calculator Tools screen | OFF | OFF | ON |
| `GYM_PASS_NFC` | Gym membership QR/barcode wallet & NFC tag launch | OFF | OFF | ON |
| `INTEGRATIONS_BACKUP` | WebDAV auto-backup, `.fit` export, geofenced gym auto-switch | OFF | OFF | ON |

**Invariant:** Switching a module OFF **never deletes user data**. Existing weigh-ins, photos, RPE ratings, medals, and chats remain safely stored in Room and included in backups.

---

## 4. Production Kotlin / Jetpack Compose Codebase Structure

Target layout under `android/app/src/main/java/com/evertrail/gymcoach/`:

```text
com.evertrail.gymcoach/
├── GymCoachApplication.kt        DI container init, WorkManager, notification channels, R2 cache config
├── MainActivity.kt               (~80 lines) edge-to-edge host, intent/NFC/widget deep-link router -> NavHost
│
├── core/
│   ├── designsystem/             GymCoachTheme ("Athletic Precision" + Light/Dark/AMOLED), GymIcons, motion tokens
│   ├── model/                    Shared pure domain models (Exercise, Workout, Set, Routine, Programme, Body, Form)
│   ├── modules/                  AppModule enum, ModulePreset, ModuleRegistry (single gating source)
│   ├── units/                    UnitConverter (kg<->lb, cm<->in), per-exercise unit formatting, rounding helpers
│   ├── di/                       AppContainer (manual DI or Hilt — start clean with AppContainer, adopt Hilt if desired)
│   └── util/                     Date/clock helpers, Result wrapper, DispatchersProvider, safe JSON utils
│
├── data/
│   ├── db/
│   │   ├── GymCoachDatabase.kt   Room DB (WAL enabled, exportSchema = true, versioned Migrations)
│   │   ├── entity/               Room @Entity classes (22 tables — see Section 5)
│   │   ├── dao/                  Reactive Flow<T> DAOs with indexed queries
│   │   ├── converters/           TypeConverters (enums, small lists)
│   │   └── LegacyJsonMigrator.kt One-time idempotent migration from gymcoach_tracker_v1.json + BodyProfileStore
│   ├── prefs/                    DataStore (units, theme, modules, rest mode, active place) + EncryptedPrefs (API keys)
│   ├── repo/                     WorkoutRepo, RoutineRepo, ExerciseRepo, FormAnalysisRepo, BodyRepo, GymPlaceRepo,
│   │                             JournalRepo, CoachRepo, BackupRepo
│   ├── media/                    CloudflareMediaManager (LRU WebP + MP4 cache), LocalMediaStore (EXIF strip!)
│   └── backup/
│       ├── ZipBackupManager.kt   Full ZIP export/restore + scheduled auto-backup worker
│       ├── WebDavBackupClient.kt Optional Nextcloud/WebDAV daily backup
│       ├── CsvExporter.kt        Full portable CSV export (workouts, weigh-ins, measurements)
│       ├── FitExporter.kt        Optional Strava .fit binary export
│       ├── PdfExporter.kt        Shareable plan & training report PDF
│       └── importer/             ExerciseFuzzyMatcher, DeclarativeCsvImporter (15+ apps), LiftosaurJsonImporter,
│                                 LiftoffJsonImporter, HevyApiImporter, AppleHealthWeightImporter
│
├── domain/                       (100% pure Kotlin — fast JVM unit tests, zero Android deps!)
│   ├── equipment/                PlateSolver (Q=4 greedy+DP, addStep), WarmupRampEngine, MachineStackSnapper
│   ├── progression/              ProgressionEngine (all 12 policies + SetSchemes + Form-Gated Overlay + TrainingMax)
│   ├── programme/                ProgrammeEngine (1-16 wk %1RM/RPE/deload resolution, pause/resume, cycle bump)
│   ├── schedule/                 ScheduleEngine (weekday grid vs rotation/queue segments, single-day override)
│   ├── circuit/                  CircuitClockEngine (Circuit, AMRAP, drift-free EMOM, Intervals, Run/Walk ladder)
│   ├── recovery/                 MuscleFatigueEngine (half-life + ACWR + velocity strain), DeloadEngine, StructuralBalanceEngine
│   ├── analytics/                RpeE1rm, VelocityRirEstimator, PrDetector (rep-range matrix + Form PR),
│   │                             StrengthLevelEngine, VolumeLandmarkEngine, LifetimeStatsEngine
│   ├── calculators/              FitnessCalculators (1RM, Plate, Warmup, RPE, DOTS, Wilks, BMI, Navy BF%, FFMI, TDEE, Protein, Water)
│   └── motivation/               StreakEngine (rest-day safe), ChallengeEngine, AwardEngine (+ Form Mastery medals), RecapBuilder
│
├── ml/                           (existing working code moved/kept cleanly — ZERO rewrite!)
│   ├── pose/                     MediaPipePoseBackend, RtmPoseOnnxBackend, PoseBackend
│   ├── trainer/                  CleaningAndAngles, CalibrateAndIdentify, Motion, MetricsAndScoring, Exercises, Schema
│   ├── profile/                  BodyProfile, BodyScanProcessor (persisted -> Room body_profiles)
│   ├── reference/                ReferenceTemplate, TemplateExtractor, DtwAligner (persisted -> Room reference_templates)
│   ├── capture/                  LiveCaptureScreen, LiveBodyScanScreen, LiveRepTracker, PreflightEvaluator
│   └── video/                    VideoBenchmarkRunner
│
├── ai/
│   ├── adapter/                  LlmProviderAdapter (Anthropic, OpenAI, Gemini, DeepSeek, OpenRouter PKCE, OpenAI-Compat/Ollama)
│   ├── streaming/                SseStreamParser, JsonSchemaFallbackLadder (json_schema -> json_object -> plain)
│   ├── contract/                 CoachConsentManifest, CoachPayloadBuilder (allowlist + declined memory), PlanHash
│   ├── validate/                 CoachValidator (set form cues), AdaptValidator (8 mutations), PlanActionValidator (20 mutations)
│   ├── MidWorkoutAdaptEngine.kt  Live adapt + stale check + offline biomechanics fallback
│   ├── SessionCoachEngine.kt     Debrief, Weekly Review, Intake & Chat orchestration
│   └── OfflinePlanBridge.kt      Zero-API Copy-for-AI / Paste-Plan parser (multi-day routines + progression hints)
│
├── platform/
│   ├── service/                  RestTimerService (3-channel + AlarmManager exact fallback + RestTimerBus)
│   ├── audio/                    VoiceCoach (TTS), HeadphoneRouter, CustomSoundPlayer
│   ├── device/                   WakeLockManager, ForgottenWorkoutNotifier, SmartReminderScheduler
│   ├── health/                   HealthConnectManager (bidirectional workouts, weight, sleep, RHR, HRV, steps, per-set HR)
│   ├── location/                 GymGeofenceManager (optional on-device arrival nudge & auto-gym switch)
│   ├── nfc/                      NfcTagHandler (launch today's routine)
│   ├── worker/                   VideoAnalysisWorker, AutoBackupWorker, HealthSyncWorker
│   └── widget/                   Glance widgets (TodayWorkoutWidget, ReadinessWidget, QuickTileService)
│
└── ui/
    ├── navigation/               Routes (typed @Serializable), GymCoachNavHost, ActiveWorkoutDock, BottomNavBar
    ├── components/               GymCard, ScoreRing, AnatomicalMuscleMap (SVG Path, 3 modes, tap),
    │                             ExerciseMediaView, PlateBarVisualizer, ShareCardRenderer, SwipeRow
    └── screens/
        ├── onboarding/           OnboardingScreen, ModulePresetPicker, InteractiveTourOverlay
        ├── today/                TodayScreen + TodayViewModel
        ├── train/
        │   ├── plan/             PlanScreen + PlanViewModel (Routines, Folders, Week/Rotation, Programmes, Starters)
        │   ├── library/          ExerciseLibraryScreen, ExerciseDetailScreen, CustomExerciseEditor, MergeExerciseSheet
        │   ├── history/          HistoryScreen, WorkoutDetailScreen, BackfillWorkoutSheet
        │   ├── logger/           ActiveWorkoutScreen, FocusView, CircuitPlayerScreen, MidWorkoutAdaptSheet,
        │   │                     PlateCalculatorSheet, ActiveWorkoutViewModel
        │   └── bodymap/          TapMuscleBuilderScreen
        ├── coach/                CoachHubScreen, CoachIntakeScreen, CoachChatScreen, SetAnalysisScreen, CustomDtwScreen
        ├── progress/             ProgressScreen (Strength, Muscles, Body, Stats) + ProgressViewModel,
        │                         MeasurementsScreen, ProgressPhotosScreen, RecapStoryScreen, MedalsScreen
        └── profile/              ProfileScreen, BodyScanScreen, GymPlacesScreen, ModulesScreen,
                                  AiSettingsScreen, BackupImportScreen (w/ Check-and-Choose), ToolsScreen,
                                  GymPassWalletScreen, IntegrationsScreen, EngineLabScreen
```

### Key Decomposition Targets
- **`MainActivity.kt`:** shrink from **895 lines → ~80 lines** (Activity chrome, intent/NFC/widget routing, and hosting `GymCoachNavHost`).
- **`TrainScreen.kt`:** break **1,689 lines** into focused screen/sheet files backed by `ActiveWorkoutViewModel`, `PlanViewModel`, `ExerciseLibraryViewModel`, and `HistoryViewModel` — each screen stays < 350 lines and easily previewable in Android Studio.
- **`TrainingEngines.kt`:** split **1,085 lines** into cohesive `domain/` packages with one focused unit test suite per file.

---

## 5. Production Room SQLite Database Schema

```mermaid
erDiagram
    GYM_PLACES ||--o{ WORKOUT_SESSIONS : hosts
    EXERCISES ||--o{ EXERCISE_ALIASES : matches
    EXERCISES }o--o| REFERENCE_TEMPLATES : dtw_template
    EXERCISES ||--o{ ROUTINE_SLOTS : scheduled_in
    EXERCISES ||--o{ WORKOUT_EXERCISES : logged_as
    EXERCISES ||--o{ PERSONAL_RECORDS : records

    ROUTINE_FOLDERS ||--o{ ROUTINES : groups
    ROUTINES ||--o{ ROUTINE_SLOTS : contains
    ROUTINES ||--o{ WORKOUT_SESSIONS : instantiates
    PROGRAMMES ||--o{ WORKOUT_SESSIONS : guides

    WORKOUT_SESSIONS ||--o{ WORKOUT_EXERCISES : contains
    WORKOUT_EXERCISES ||--o{ WORKOUT_SETS : logs
    WORKOUT_SETS ||--o| FORM_ANALYSES : attaches
    BODY_PROFILES ||--o{ FORM_ANALYSES : calibrates

    GYM_PLACES {
        string id PK
        string name
        string equipmentJson
        string barDefaultsJson "olympic,womens,ez,trap,smith"
        string platesJson "weight->pairCount"
        string dumbbellsJson "sorted owned weights"
        string stackWeightsJson "exId->pin weights"
        double latitude "nullable, local only"
        double longitude "nullable, local only"
        int radiusM "nullable"
        boolean isDefault
    }

    EXERCISES {
        string id PK
        string name
        string primaryMuscle
        string secondaryMusclesJson
        string equipment
        string mechanic "compound|isolation"
        string force "push|pull|static"
        string level
        boolean isBodyweight
        boolean isAssisted
        boolean isUnilateral
        boolean isPairedDumbbell
        string logMode "REPS|TIME|CARDIO"
        string unitOverride "nullable kg|lb"
        double defaultIncrementKg
        string posePresetKey "nullable"
        string referenceTemplateId FK "nullable"
        string mediaPath "nullable"
        string videoPath "nullable"
        string instructionsJson
        string stickyNote
        boolean isFavorite
        boolean isCustom
        string mergedIntoId "nullable"
    }

    EXERCISE_ALIASES {
        string alias PK "normalized lowercase"
        string exerciseId FK
        string source "builtin|user|import"
    }

    ROUTINE_FOLDERS {
        string id PK
        string name
        int orderIndex
    }

    ROUTINES {
        string id PK
        string folderId FK "nullable"
        string name
        string splitTag
        string routineType "REGULAR|CIRCUIT|AMRAP|EMOM|INTERVALS"
        string defaultProgression
        int orderIndex
        long createdAtMs
        long updatedAtMs
    }

    ROUTINE_SLOTS {
        string id PK
        string routineId FK
        string exerciseId FK
        int orderIndex
        string supersetGroupId "nullable"
        string sgMetaJson "name,rest,gap,circuitConfig"
        string backupExerciseIdsJson "planned swaps"
        string setScheme "STRAIGHT|TOPSET_BACKOFF|PYRAMID"
        int backoffPct "nullable"
        int targetSets
        int maxSets "for TRIPLE"
        int targetRepMin
        int targetRepMax
        int targetDurationSec "nullable"
        double targetRir
        double maxRpe "nullable 7.0..9.5"
        int restSeconds
        string progressionPolicy
        double trainingMaxKg "nullable 531/accum"
        string warmupConfigJson "auto|custom|off"
    }

    PROGRAMMES {
        string id PK
        string name
        string scheduleJson "weekdays or rotation sequence"
        string weeksJson "1..16 wks: deload,rpe,per-ex %1RM"
        long startedOnEpochDay "nullable"
        long pausedOnEpochDay "nullable"
        int cycle
        boolean isActive
    }

    SCHEDULE_CONFIG {
        string id PK "singleton"
        string mode "WEEK|ROTATION"
        string weekdayMapJson "0..6 -> routineIds"
        string dayOverridesJson "iso -> routineIds"
        string rotationSeqJson "routineIds + 'rest'"
        int rotationCursor
        int deloadEveryWeeks "0 or 4..12"
        long nextDeloadEpochDay "nullable"
    }

    WORKOUT_SESSIONS {
        string id PK
        string routineId FK "nullable"
        string programmeId FK "nullable"
        string gymPlaceId FK "nullable"
        string name
        long startedAtMs
        long finishedAtMs "nullable"
        int pausedDurationSec
        double bodyweightKg "stamped for BW math"
        boolean isDeload
        boolean noProg
        int sleepScore "nullable 1..5"
        int energyScore "nullable 1..5"
        int hrAvg "nullable"
        int hrMax "nullable"
        int activeKcal "nullable"
        string notes
        double totalVolumeKg
        string debriefJson "nullable"
    }

    WORKOUT_EXERCISES {
        string id PK
        string sessionId FK
        string exerciseId FK
        int orderIndex
        string supersetGroupId "nullable"
        string sgMetaJson "nullable"
        string swappedFromExerciseId "nullable"
        int routineSlotIndex "nullable"
        string unitOverride "nullable"
        boolean isUnilateral
        boolean isPairedDumbbell
        string notes
    }

    WORKOUT_SETS {
        string id PK
        string workoutExerciseId FK
        int setIndex
        string setType "WARMUP|WORKING|TOP|BACKOFF|DROP|FAILURE|REST_PAUSE|CLUSTER"
        double weightKg
        int reps
        int leftReps "nullable"
        int rightReps "nullable"
        int durationSec "nullable"
        double distanceKm "nullable"
        double inclinePct "nullable"
        int warmupPct "nullable"
        boolean isBareBar
        double rir "nullable"
        double rpe "nullable"
        int hrAvg "nullable"
        string note
        boolean completed
        long completedAtMs "nullable"
        string formAnalysisId FK "nullable"
        string prBadgesJson
    }

    FORM_ANALYSES {
        string id PK
        string source "LIVE|VIDEO"
        string exerciseKey
        string trainingStyle
        string analysisQuality
        string angleMode "2D|3D"
        int setScore
        int repCount
        double avgLiftS
        double avgLowerS
        double peakSpeedMs "nullable"
        double velocityLossPct "nullable"
        int scoreTrendDelta "nullable"
        double yawErrorDeg "nullable"
        string topFix
        string reportJson "~2-5 KB full report"
        string coachResponseJson "nullable"
        boolean bodyProfileUsed
        long createdAtMs
    }

    PERSONAL_RECORDS {
        string id PK
        string exerciseId FK
        string workoutSetId FK
        string kind "WEIGHT|REP|VOLUME|E1RM|FORM_SCORE|TIME|DISTANCE"
        int repBucket "nullable 1,3,5,8,10,12"
        double value
        long achievedAtMs
    }

    BODY_WEIGHINS {
        string id PK
        long recordedAtMs
        double weightKg
        string source "MANUAL|HEALTH_CONNECT|IMPORT"
        string note
    }

    BODY_MEASUREMENTS {
        string id PK
        long recordedAtMs
        string key "neck..calf,bf,bp,custom"
        double value
        double leftValue "nullable"
        double rightValue "nullable"
        double bpLow "nullable"
        int pulse "nullable"
        string unit
    }

    PROGRESS_PHOTOS {
        string id PK
        long takenAtMs
        string localPath "EXIF stripped, private dir"
        string poseTag "front|side|back"
        string note
    }

    BODY_PROFILES {
        string id PK
        double heightCm
        double torsoCm
        double thighCm
        double shinCm
        double upperArmCm
        double forearmCm
        double shoulderWidthCm
        string scanMethod "full|split"
        long scannedAtMs
    }

    REFERENCE_TEMPLATES {
        string id PK
        string name
        string cameraView "side|front"
        string primaryJoint
        double toleranceDeg
        string templateJson
        long createdAtMs
    }

    JOURNAL_NOTES {
        string id PK
        long createdAtMs
        string title
        string body
        string mediaPathsJson
    }

    GYM_PASSES {
        string id PK
        string gymPlaceId FK "nullable"
        string label
        string codeValue
        string codeFormat "QR|CODE128|EAN13|AZTEC"
    }

    AWARDS_PROGRESS {
        string awardId PK
        long unlockedAtMs "nullable"
        double currentValue
        boolean celebrated
    }

    AI_COACH_MESSAGES {
        string id PK
        string task "FORM_SET|ADAPT|DEBRIEF|REVIEW|ASK|CREATE"
        string role "user|assistant|proposal"
        string contentJson
        string planHash "nullable"
        boolean declined
        long createdAtMs
    }

    AI_COACH_SNAPSHOTS {
        string id PK
        long createdAtMs
        string routinesJson "pre-apply Undo snapshot"
        string scheduleJson
        string programmesJson
        string label
    }
```

### Safe Migration Strategy (Legacy JSON → Room v1)
1. On first launch after upgrade, detect `gymcoach_tracker_v1.json` in `filesDir` (plus existing `BodyProfileStore` and `ReferenceTemplate` prefs/files).
2. Copy original JSON to `gymcoach_tracker_v1.json.bak` before any transformation.
3. Import inside a single Room `withTransaction { ... }` block on `Dispatchers.IO`: `places`, `routines`, `history`, `activeSession`, `customExercises`, `exerciseNotes`, `bodyProfile`, `referenceTemplates`.
4. Mark `legacy_migrated_v1 = true` in DataStore only after transaction commits; keep `.bak` intact for recovery.

---

## 6. Concurrency, Performance & Security Architecture

| Layer | Production Standard | Why It Matters |
| :--- | :--- | :--- |
| **Database IO** | Room with `JournalMode.WRITE_AHEAD_LOGGING`, all writes on `Dispatchers.IO`, reads exposed as `Flow<T>`. | Eliminates main-thread jank and ANRs during rapid set logging and 1-year history charts. |
| **UI State** | Immutable `@Immutable` `UiState` data classes driven by `viewModel.uiState.collectAsStateWithLifecycle()`. | Stops unnecessary recompositions during 1-second rest ticks and 30 fps live camera overlays. |
| **Background Work** | `WorkManager` (`VideoAnalysisWorker`, `AutoBackupWorker`, `HealthSyncWorker`) + `RestTimerService` (`specialUse` FGS + `AlarmManager` exact alarm fallback). | Long 4K video analysis and daily backups survive app switching and OEM Doze. |
| **Media Memory** | Downscaled `ImageDecoder` / LRU disk cache capped at user-configured MB (`CloudflareMediaManager`); strip EXIF GPS metadata before saving any user photo/video (`LocalMediaStore`). | Prevents OOMs and protects user location privacy. |
| **API Key Security** | **Debug/BYOK:** `EncryptedSharedPreferences` backed by Android Keystore, per-provider key slots (switching provider never clears keys). **Public Play Release:** zero baked `BuildConfig.DEEPSEEK_API_KEY`; route Pro AI traffic through a thin authenticated HTTPS proxy with rate limits. | Prevents APK reverse-engineering key theft while preserving free local/BYOK use. |
| **AI Safety Boundary** | `CoachPayloadBuilder` strict allowlist + `CoachConsentManifest` generated from same enum + `PlanActionValidator` (20 mutations) + `AdaptValidator` (8 mutations) + `plan-hash` stale check + 1-tap `AI_COACH_SNAPSHOTS` Undo + `CoachValidator` numeric proof check. | LLM output can never corrupt completed logs, invent exercises, hallucinate biomechanics numbers, or silently send unconsented fields. |
