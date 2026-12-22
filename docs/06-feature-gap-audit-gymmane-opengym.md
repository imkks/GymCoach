# 06 — Feature Gap Audit: GymMane & openGym vs. GymCoach

This audit diffs the freshly cloned reference repositories — **[InlitX/GymMane](https://github.com/InlitX/GymMane)** (`/tmp/GymMane`) and **[DuarteSantos8/openGym](https://github.com/DuarteSantos8/openGym)** (`/tmp/openGym`) — against the current **GymCoach** Android codebase under [android/app/src/main/java/com/evertrail/gymcoach/](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/) (branch `feature-gymtrack`, `HEAD = 71e70af`).

> [!NOTE]
> **Purpose of this doc:** Pin down (1) what is already shipped in GymCoach's Rogue Fusion tracker v1, (2) concrete bugs and technical debt discovered in the live Kotlin code, (3) every missing or partial gym-tracking feature across 8 domains with a production priority rating, and (4) explicit non-goals to keep v1 fast and focused.

---

## 1. Executive Summary & Audit Scope

GymCoach already owns a category-defining moat that neither GymMane nor openGym has: **on-device 30 fps biomechanical pose analysis** ([MediaPipePoseBackend.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/pose/MediaPipePoseBackend.kt), [RtmPoseOnnxBackend.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/pose/RtmPoseOnnxBackend.kt)), yaw-compensated 2D/3D scoring, `velocityLossPct`, `scoreTrendDelta`, One-Time Body Scan ([BodyProfile.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/profile/BodyProfile.kt), [BodyScanProcessor.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/profile/BodyScanProcessor.kt)), custom exercise DTW ([TemplateExtractor.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/reference/TemplateExtractor.kt), [DtwAligner.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/reference/DtwAligner.kt)), and an anti-hallucination set coach ([CoachValidator.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/llm/CoachValidator.kt)).

On top of that, **Rogue Fusion v1** already ships:
- Core tracker models ([WorkoutModels.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/tracker/WorkoutModels.kt)): 18 `MuscleGroup`s, 8 `EquipmentKind`s, 7 `SetType`s (`WARMUP`, `WORKING`, `TOP`, `BACKOFF`, `DROP`, `FAILURE`, `REST_PAUSE`), 8 `ProgressionPolicy` enum entries, 5 `PrKind`s, 3 `RestAlarmMode`s, `GymPlace`, `RoutineTemplate`, `WorkoutSession`, `ActiveRestTimer`, `CloudflareMediaConfig`, `LlmProviderConfig`.
- Curated 48-lift offline catalog + 3 PPL starter routines ([ExerciseCatalog.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/tracker/ExerciseCatalog.kt)) with Cloudflare R2 sync/cache ([CloudflareMediaManager.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/media/CloudflareMediaManager.kt), [ExerciseMediaView.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/ui/components/ExerciseMediaView.kt)).
- Fusion engines ([TrainingEngines.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/tracker/TrainingEngines.kt)): `RpeE1rm` (empirical RPE table + Epley fallback), `VelocityRirEstimator`, `PlateSolver` (Q=4 greedy + DP + `addStep`), `WarmupRampEngine`, `FormGatedProgressionEngine`, `MuscleFatigueEngine` (half-life + ACWR + basic reactive deload), `StructuralBalanceEngine` (3 ratios), `PrDetector`, `ExerciseFuzzyMatcher`, `MultiFormatCsvImporter`, `OfflinePlanBridge`.
- 3-channel foreground rest timer ([RestTimerService.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/tracker/RestTimerService.kt)) with `-15s` / `+15s` / `Skip` notification actions.
- Live mid-workout `adapt` ([MidWorkoutAdaptEngine.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/llm/MidWorkoutAdaptEngine.kt)) with 8 closed mutations, stale-check guard, and deterministic offline fallback.
- Session debrief, weekly block review, shareable text recap, and `CoachConsentManifest` ([SessionCoachEngine.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/llm/SessionCoachEngine.kt)).
- 5-tab Compose UI (`HOME`, `TRAIN`, `LIVE`, `PROGRESS`, `PROFILE`) with `ActiveWorkoutDock` ([MainActivity.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/MainActivity.kt)).

**What is missing:** Deep day-to-day production polish across gym-floor ergonomics, dedicated Library & History screens, complete progression & periodization engines, real Room persistence, full body/measurement/photo tracking, anatomical SVG muscle maps, circuits/EMOM/AMRAP, calculators, native multi-provider AI streaming, 15+ app importers with real date parsing, Health Connect, widgets, and modular feature toggles.

---

## 2. Immediate Codebase Debt & Bugs to Fix First

Before adding new features, fix these 11 concrete gaps found in the current Android codebase:

| # | Area | Exact File Path | Current Defect / Risk | Production Fix |
| :- | :--- | :--- | :--- | :--- |
| 1 | **Main-thread JSON persistence** | [WorkoutStore.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/tracker/WorkoutStore.kt) | Serializes the entire `TrackerState` (all history, remote catalog, notes) into `gymcoach_tracker_v1.json` synchronously on the main thread on every keystroke, set check, or rest tick. | Replace with **Room (SQLite + WAL)** on `Dispatchers.IO` + DataStore for prefs; keep atomic JSON only for legacy import/backup. |
| 2 | **Ephemeral Form Analyses** | [MainActivity.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/MainActivity.kt) | `recentSets` (`AnalyzedSetRecord`) lives only in `remember { mutableStateListOf() }`. Restarting the app wipes detailed per-rep form metrics and `onOpenLinkedAnalysis(recordId)` breaks. | Persist full `FormAnalysis` reports in Room `form_analyses` table keyed by `id` and linked from `workout_sets.form_analysis_id`. |
| 3 | **God-Composables / No MVVM** | [MainActivity.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/MainActivity.kt) (~895 lines), [TrainScreen.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/ui/screens/TrainScreen.kt) (~1689 lines) | All app state, side effects, navigation, and persistence sit in `GymCoachApp()`; `TrainScreen` mixes idle dashboard, active logger, editors, plate calculator, picker, and adapt dialog. | Split into typed **Navigation Compose**, Repository layer, and per-feature `ViewModel` + `StateFlow<UiState>`. |
| 4 | **Incomplete Progression Policies** | [TrainingEngines.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/tracker/TrainingEngines.kt) (`FormGatedProgressionEngine`) | Declares `TRIPLE`, `STEADY`, and `GREYSKULL` in `ProgressionPolicy`, but `TRIPLE` never adds sets, `STEADY` does not enforce all-sets +1 rep gating, and `GREYSKULL` lacks AMRAP final-set 2× jump. | Implement pure per-policy handlers matching openGym's exact state rules + unit tests per policy. |
| 5 | **Broken CSV Import Dates & Drop-Off** | [TrainingEngines.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/tracker/TrainingEngines.kt) (`MultiFormatCsvImporter`) | Recognizes only 4 formats (`Hevy`, `Strong`, `FitNotes`, `Generic / openGym`), silently skips unmatched exercises with no review UI, and fabricates dates (`baseTime + sIdx * 86_400_000L`) instead of parsing CSV timestamps. | Support 15+ formats with real ISO/locale date parsing, duplicate-day detection, and a **Check-and-Choose** exercise mapping UI that saves learned aliases. |
| 6 | **Incomplete `GymPlace` Editor** | [TrainScreen.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/ui/screens/TrainScreen.kt) (`GymPlaceEditorDialog`) | Edits only `name`, `barWeightKg`, and equipment toggles. No UI to edit `plateInventory` pair counts, `ownedDumbbells`, multiple bar types (EZ/Trap/Smith/Women's), or custom machine weight stacks. | Build a dedicated `GymPlacesScreen` with full per-gym bars, plates, dumbbells, and machine stack editors. |
| 7 | **LLM Adapter & Key Security** | [LlmCoachClient.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/llm/LlmCoachClient.kt), [SessionCoachEngine.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/llm/SessionCoachEngine.kt), [build.gradle.kts](file:///Users/krish/Developer/tennis-engine/android/app/build.gradle.kts) | Assumes OpenAI-compat `Authorization: Bearer` + `choices[0].message.content` (breaks native Anthropic `x-api-key` and native Gemini); no SSE streaming; no flat JSON Schema fallback ladder; no `max_completion_tokens` handling for reasoning models; BYOK keys sit in plain memory/`BuildConfig`. | Build native per-provider HTTP adapters with SSE streaming, schema fallback ladder, reasoning-token handling, and `EncryptedSharedPreferences` (Android Keystore) + Pro HTTPS proxy for public builds. |
| 8 | **Scalar Bodyweight Only** | [WorkoutModels.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/tracker/WorkoutModels.kt) (`TrackerState.bodyweightKg`) | Single float field — no weigh-in history, rolling 7-day trend, goal line, weekly rate, or body tape measurements. | Move to Room `body_weighins`, `body_measurements`, and `progress_photos` tables. |
| 9 | **Primitive Muscle Map** | [ProgressScreen.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/ui/screens/ProgressScreen.kt) (`MuscleBodyCanvas`) | Draws simple rounded rectangles, supports Readiness mode only, has no tap-on-canvas hit testing, and lacks male/female anatomical silhouettes. | Replace with interactive **anatomical SVG/vector Compose `Path` map** supporting **3 modes** (Volume MEV/MAV/MRV, Recovery, Untrained) + tap-muscle-to-filter/build. |
| 10 | **Missing Library & History Views** | [TrainScreen.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/ui/screens/TrainScreen.kt) | No standalone browsable Exercise Library or per-exercise history screen; recent workouts are capped at 8 read-only cards with no Workout Detail, search, calendar, or post-hoc editing. | Add dedicated `ExerciseLibraryScreen`, `ExerciseDetailScreen` (tabs: Demo / History / Records / Form), `HistoryScreen` (calendar + list), and `WorkoutDetailScreen` (edit/repeat/merge/backfill). |
| 11 | **R2 Exercise Media Licensing** | [05-cloudflare-r2-media-setup.md](file:///Users/krish/Developer/tennis-engine/docs/05-cloudflare-r2-media-setup.md), `/tmp/openGym/README.md` | **Critical legal blocker:** `openGym/README.md` explicitly states that its exercise stills and animations are **© Aliaksandr Makatserchyk (Gym visual)**, licensed for openGym only (not AGPL/public domain). | Before any public Play Store release, replace with `yuhonas/free-exercise-db` (Unlicense), original GymCoach-filmed clips on R2, or a paid commercial Gym Visual license. |

> [!TIP]
> **Already Fixed Since Earlier Audit:** `CoachValidator.collectMeasuredNumbers()` in [CoachValidator.kt](file:///Users/krish/Developer/tennis-engine/android/app/src/main/java/com/evertrail/gymcoach/llm/CoachValidator.kt) already whitelists `camera_yaw_error_deg`, `set.velocity_loss_pct`, and `set.score_trend_delta`, and `LlmCoachClient.kt` already implements the 1-round validation repair loop. What remains for AI Coach v2 is extending validation to plan/routine/programme mutations (`PlanActionValidator`).

---

## 3. Complete 8-Domain Feature Gap Matrix

Priority legend:
- **P0 Core:** Required for daily production reliability & replacing Strong/Hevy.
- **P1 Core:** High-value differentiation & retention for full v1.0 Play Store launch.
- **Opt-In Module:** Ships behind `Settings → Modules` so users who want a minimal logger never see clutter.
- **Post-v1:** Great roadmap features for v1.1–v1.4 after core launch.
- **Skip:** Explicitly excluded to protect app focus.

### Domain 1 — Active Workout & Gym-Floor Ergonomics

| Feature | Source | Current GymCoach Status | Production Priority | GymCoach Biomechanics Fusion Edge |
| :--- | :--- | :--- | :--- | :--- |
| **Pre-filled previous set ghosts** | GymMane / openGym | Shipped (placeholders in `ActiveSetRow`) | P0 Core | Also show previous **Form Score** & `velocityLossPct` beside ghost load. |
| **Set types (`WARMUP`, `TOP`, `BACKOFF`, `DROP`, `FAILURE`, `REST_PAUSE`)** | GymMane / openGym | Shipped (`SetType` enum) | P0 Core | Exclude warmups cleanly everywhere; tag form-broken sets separately. |
| **Cluster sets** (`reps` mini-blocks + intra-rest) | GymMane (`SetKind.cluster`) | Missing | P1 Core | Track velocity recovery across cluster mini-sets. |
| **Pyramid sets** (per-set custom reps/weight/rest) | openGym (`pyramid.js`) | Missing | P1 Core | Exclude pyramids automatically from straight-set progression (match openGym rule). |
| **Timed / isometric sets** (planks, hangs, carries) | openGym (`rep-hold.ts`, `exercise-time.js`) | Missing | P0 Core | Attach hold-angle stability check (e.g., plank sag) via MediaPipe. |
| **Assisted & weighted bodyweight math** (`BW + load` / `BW − assist`) | openGym (`bw-load.js`) | Partial (`isBodyweight` only; no assist flag) | P0 Core | Accurate structural balance ratios for dips, pull-ups, assisted machines. |
| **Cardio logging** (duration, distance, speed, incline, kcal) | GymMane / openGym (`activities.js`, `speed.js`, `incline.js`) | Missing | P1 Core | Keeps hybrid athletes inside one logbook without bloating strength UI. |
| **Focus / Card View vs. List View toggle** | openGym (`FocusView.jsx`) | Missing (List only) | P1 Core | Focus View gives a huge **Form Check** + plate badge + rest ring for 1-handed gym use. |
| **Swipe-to-delete (w/ Undo) & swipe-to-copy set** | openGym (`use-swipe-row.js`) | Missing (no set delete/copy gesture!) | P0 Core | Critical gym-floor fix — right now you cannot even delete a set row in `TrainScreen`. |
| **Per-set notes** | openGym (`set-notes.js`) | Missing (sticky exercise note only) | P1 Core | Useful for belt/wraps/grip/pain context; excluded from AI `adapt` by default. |
| **Keep screen awake (WakeLock)** | GymMane (`screen_awake.dart`) / openGym (`wakelock.js`) | Missing | P0 Core | Essential during active set & live camera standby. |
| **Accidental touch lock** (pocket/watch guard) | GymMane (`sessionLocked`) | Missing | P1 Core | Lock controls when phone sits on bench/tripod during recording. |
| **RestGlow visual screen flash** (loud gyms) | GymMane (`rest_glow.dart`) / openGym (`rest-alert.js`) | Missing | P1 Core | Flashes edge glow when rest ends while headphones are off or music is loud. |
| **TTS Voice Rest Coach & spoken cues** | GymMane (`voice_coach.dart`) / openGym (`spoken-cues.js`) | Missing | Opt-In Module | Announce *"10 seconds left — Squat 100 kg × 8, cue: brace & hit depth."* |
| **Headphone-aware routing + custom rest sounds + `SCHEDULE_EXACT_ALARM`** | GymMane (`headphones.dart`, `notif_sound.dart`) / openGym (`exact-alarm.js`, `user-sounds.js`) | Missing (basic 3 channels only) | P1 Core | Prevents missed alerts on Samsung/Xiaomi Doze; plays chime in earbuds only. |
| **Smart superset auto-advance & end-of-group rest** | openGym (`supersetFlow.js`, `superset-meta.js`) | Partial (`supersetGroupId` label only) | P0 Core | Rest timer must fire after the **final** exercise in a superset, not between A1→A2; add optional `sgGap`. |
| **Pause / resume active workout & start countdown** | openGym (`workout-pause.js`) / GymMane (`start_countdown.dart`) | Missing | P1 Core | Clean duration tracking during interruptions; 3-2-1 start countdown before live capture/EMOM. |
| **Forgotten-workout overnight guard** | openGym (`forgotten-workout.js`) | Missing | P1 Core | Prompts to trim/finish/discard a session left open > 3 hours instead of logging a 14-hour workout. |
| **Post-workout "Update routine template?" prompt** | openGym (`routine-update.ts`) | Missing | P0 Core | After swapping/adding exercises or sets, ask once whether to keep the change in the routine. |
| **Planned backup exercises per slot** | openGym (`swap-plan.ts`) | Missing (manual search swap only) | P1 Core | 1-tap swap to your pre-chosen alternative when a rack/machine is taken. |
| **Per-exercise `kg` / `lb` unit override** | openGym (`ex-unit.js`) | Missing (hardcoded `kg`) | P0 Core | Lets metric lifters log a pound-labeled cable stack honestly without conversion drift. |
| **Weight typo guard** | openGym (`typo-check.js`) | Missing | P1 Core | Soft confirmation if a logged load jumps > 35% above history (catches `1000` instead of `100`). |
| **Live session volume progress bar** | openGym (`workout-card.js`) | Partial (text counter only) | P1 Core | Visual progress bar showing completed/planned sets + live tonnage. |

### Domain 2 — Circuits, Conditioning & Tap-to-Build

| Feature | Source | Current GymCoach Status | Production Priority | GymCoach Biomechanics Fusion Edge |
| :--- | :--- | :--- | :--- | :--- |
| **Circuit Player** (rounds + station gap + round rest) | GymMane (`circuit.dart`) / openGym (`circuit.js`) | Missing | Opt-In Module | Drift-free wall-clock step transitions survive screen lock. |
| **AMRAP mode** (time cap, rounds + partial reps score) | openGym (`circuit.js`) | Missing | Opt-In Module | Track pacing drop-off round by round. |
| **EMOM mode** (drift-free `start + n × every`, alternating stations) | openGym (`circuit.js`) | Missing | Opt-In Module | Remainder of each minute becomes rest automatically. |
| **Tabata / Intervals + Run/Walk ladder** (`RUNWALK` 10-level progression) | openGym (`circuit.js`) | Missing | Opt-In Module | Auto-advances after 3 completed sessions per level. |
| **Tap-muscle-to-generate-session** | GymMane (`train_screen.dart` body map) | Missing | P1 Core | Tap Chest + Triceps on anatomical SVG → builds a ready workout filtered by active `GymPlace`. |

### Domain 3 — Planning, Scheduling & Periodization

| Feature | Source | Current GymCoach Status | Production Priority | GymCoach Biomechanics Fusion Edge |
| :--- | :--- | :--- | :--- | :--- |
| **Weekday calendar + single-day move** | openGym (`day-pick.ts`) | Missing (flat routine list) | P0 Core | Move Leg Day to Thursday without mutating the weekly template. |
| **Rolling Rotation / Queue** (`A → B → rest → C → A`, repeats allowed) | openGym (`rotation.js`, `queue.ts`) | Missing | P1 Core | Missed days never break your split; shows exact "Up Next" session. |
| **Routine Folders, duplicate, drag-to-reorder** | GymMane (`routine_folder.dart`) / openGym (`routine-folders.js`, `use-list-reorder.js`) | Missing (basic add/edit/delete; no drag reorder!) | P0 Core | Essential for organizing PPL, Upper/Lower, Deload, and Travel folders. |
| **Starter Program Gallery** (PPL, Upper/Lower, Full Body, 5×5, GZCLP, 5/3/1, PHUL) | GymMane (`program_templates.dart`) / openGym (`starter.js`, `routine-library.js`) | Partial (3 PPL starters only) | P1 Core | Instant onboarding with pre-mapped `posePresetKey` lifts. |
| **Mini muscle-map preview on routine cards** | openGym (`WorkoutThumb.jsx`) | Missing | P1 Core | Instantly see which muscles a routine hits before opening it. |
| **Shareable plan file (`.json`) & printable PDF** | GymMane (`plan_share.dart`, `plan_pdf.dart`) / openGym (`plan-share.js`, `print-doc.js`) | Missing | Post-v1 | Export/import full routines & programmes cleanly between users. |
| **1–16 Week Programmes / Mesocycles** (`%1RM`, `RPE`, deload weeks, pause/resume, cycle bump) | openGym (`programmes.js`) | Missing (manual Deload toggle only) | P1 Core | Auto-overrides session targets from week %1RM; integrates form-gated deload trigger. |
| **Full 12-policy Progression Engine** (`off`, `linear`, `greyskull`, `double`, `steady`, `triple`, `undulating`, `density`, `ladder`, `time`, `wendler`, `accumulation`) | openGym (`progression.ts`, `training-max.ts`, `ladders.js`) | Partial (enum has 8; `TRIPLE`, `STEADY`, `GREYSKULL` incomplete; missing `undulating`, `density`, `ladder`, `time`, `wendler`, `accumulation`) | P1 Core | Overlay **Form-Gated Progression** (`Form ≥ 80` to advance; `< 65` hold/reduce) on every policy! |
| **Set Schemes (`straight`, `topSet` + backoff %, `pyramid`) & RPE cap (`7.0..9.5`)** | GymMane (`progression.dart`) / openGym (`backoff.js`) | Partial (`SetType.TOP`/`BACKOFF` exist, no auto-computed backoff %) | P1 Core | Automatically calculate `-10%` to `-25%` back-off load from Top Set. |
| **Scheduled Deload Cadence** (`4..12 wks`, Shift +1 wk, Skip) | openGym (`deload-cycle.js`) | Partial (reactive trigger only; no scheduled cadence/snooze) | P1 Core | Combine scheduled cadence with objective `scoreTrendDelta` decay. |

### Domain 4 — Multi-Gym Equipment & Check-In

| Feature | Source | Current GymCoach Status | Production Priority | GymCoach Biomechanics Fusion Edge |
| :--- | :--- | :--- | :--- | :--- |
| **Full `GymPlace` Plate / Dumbbell Inventory Editor** | GymMane (`places_screen.dart`) / openGym (`gym-inventory.ts`, `plates.ts`, `dumbbells.ts`) | Partial (backend model exists; UI cannot edit plates or dumbbells) | P0 Core | Accurate plate math & warm-up ramps for home racks and hotel gyms. |
| **Multi-bar defaults** (Olympic 20 kg, Women's 15 kg, EZ, Trap, Smith) | openGym (`bar.ts`) | Missing (1 `barWeightKg` per gym) | P1 Core | Prevents wrong plate counts on EZ-bar curls vs. trap-bar deadlifts. |
| **Custom per-machine weight stacks** (odd steps like 5/12/20/27 kg) | openGym (`gym-inventory.ts`, `machine-kinds.js`) | Missing | P1 Core | Snaps progression & AI `adapt` strictly to real stack pins. |
| **On-device geofenced auto-gym switch & arrival nudge** | openGym (`gym-auto.js`, `gym-reminder.js`) | Missing | Opt-In Module | Walks into Home Rack → auto-switches plates/dumbbells & nudges to start today's workout (privacy: coords stay local). |
| **Gym Membership QR/Barcode Pass Wallet** | GymMane (`gym_pass_screen.dart`, `pass_scan.dart`) | Missing | Opt-In Module | Instant check-in card from Home or Quick Tile. |
| **NFC Tag Quick-Start** (tap sticker on gym bag/rack) | GymMane (`nfc_tags.dart`) / openGym (`nfc.js`) | Missing | Opt-In Module | Opens today's scheduled workout immediately. |

### Domain 5 — Exercise Library, History & Journal

| Feature | Source | Current GymCoach Status | Production Priority | GymCoach Biomechanics Fusion Edge |
| :--- | :--- | :--- | :--- | :--- |
| **Dedicated Exercise Library screen** (search, muscle/equipment/mechanic/level filters, Favorites) | GymMane (`exercises_screen.dart`) / openGym (`Library.jsx`, `favourites.js`) | Missing (only modal picker inside active workout!) | P0 Core | Badge every AI-form-ready lift (`10+` built-in presets + user DTW templates). |
| **Exercise Detail screen** (tabs: Demo / Instructions / History / Records / Form Trends) | GymMane (`exercise_detail_screen.dart`) / openGym (`exercise-history.js`) | Partial (modal dialog only, no history/records chart) | P0 Core | Show dual **e1RM vs. Form Score** trend and most-common form mistake per lift! |
| **Exercise Merge Tool** (deduplicate imported names) | openGym (`exercise-merge.js`) | Missing | P1 Core | Cleanly merges history & PRs after CSV imports. |
| **Custom Exercise CRUD** (name, muscles, eq, local photo/GIF/video w/ EXIF strip, 1-tap DTW) | GymMane / openGym (`media-ingest.js`, `exif-date.js`) | Partial (`customExercises` field exists; no create/edit UI in Train) | P0 Core | Seamlessly bridges Custom Exercise creation into `CustomExerciseScreen` (DTW). |
| **Full History Calendar & Searchable Log** | GymMane (`history_screen.dart`) / openGym (`History.jsx`) | Partial (8 read-only cards in `TrainScreen`) | P0 Core | Filter sessions by muscle, routine, PRs, or analyzed form score. |
| **Workout Detail + Post-hoc Edit / Delete / Repeat / Merge / Backfill paper workout** | GymMane (`workout_view_screen.dart`) / openGym (`session-edit.js`, `session-repeat.js`, `session-merge.js`, `backfill.js`) | Missing | P0 Core | Automatically recompute PRs and pure-history progression after any edit or backfill. |
| **Training Journal** (dated notes + attached local photos/videos) | GymMane (`notes_screen.dart`) / openGym (`Journal.jsx`, `day-notes.js`) | Missing | Opt-In Module | Keep mobility notes, soreness checks, and coach takeaways searchable. |

### Domain 6 — Body Tracking, Analytics, Calculators & Motivation

| Feature | Source | Current GymCoach Status | Production Priority | GymCoach Biomechanics Fusion Edge |
| :--- | :--- | :--- | :--- | :--- |
| **Bodyweight History + 7d EMA Trend + Goal Line + Weekly Rate Band** | GymMane (`measures_screen.dart`) / openGym (`weigh-ins.js`, `WeightRate.jsx`) | Missing (single scalar `bodyweightKg`) | P1 Core | Automatically stamps latest weigh-in onto new sessions for BW lift ratios. |
| **12 Body Tape Measurements (sided L/R) + Custom Metrics** | GymMane (`measure.dart`: neck, shoulders, chest, arm L/R, forearm L/R, waist, abdomen, hips, thigh L/R, calf L/R, BF%, BP) | Missing | P1 Core | Compare L/R tape asymmetry alongside unilateral rep asymmetry! |
| **Local Progress Photos Timeline + Before/After Compare Slider** | GymMane (`timeline_screen.dart`, `compare_screen.dart`) / openGym (`photo-compare.js`) | Missing | Opt-In Module | 100% local private storage (EXIF stripped, excluded from LLM payloads). |
| **Anatomical SVG 3-Mode Muscle Map** (Volume MEV/MAV/MRV, Recovery, Untrained) + Male/Female silhouettes + Tap Interaction | GymMane (`body_svg.dart`, `body_svg_female.dart`) / openGym (`body-paths.js`, `recovery-view.js`) | Partial (crude rectangles, Recovery only, no tap hit-test) | P1 Core | Flag high-fatigue **technique-breakdown** muscles in a distinct pulse/tint. |
| **Muscle Volume Goals & Radar Chart** | GymMane (`muscle_goals_sheet.dart`, `muscle_radar.dart`) / openGym (`muscle-targets.js`) | Missing | P1 Core | Weekly MEV/MAV/MRV targets per muscle group. |
| **Rep-Range PR Matrix** (1RM, 3RM, 5RM, 8RM, 10RM, 12RM) | GymMane / openGym (`set-records.js`) | Partial (5 PR badges per set, no historical matrix) | P1 Core | Add **Best Form Score PR @ Weight** column. |
| **Strength Levels & Relative Strength** (`% BW`, DOTS, Wilks) | openGym (`strength-level.js`, `relative-strength.js`) | Missing | Opt-In Module | Calibrate expectations using `BodyProfile` lever-arm ratios. |
| **Expanded Structural Balance** (Poliquin, Thibaudeau, ATG templates) | openGym (`structuralBalanceTemplates.js`) | Partial (3 basic ratios only) | P1 Core | Full upper/lower/rotator templates with femur/arm adjustment from `BodyProfile`. |
| **Year-Long Heatmap & Lifetime Totals** (total kg lifted, hours, workouts) | openGym (`lifetime.js`) | Partial (12-week heatmap only) | P1 Core | Toggle 12-week vs. 52-week heatmap + milestone totals. |
| **12 Built-In Fitness Calculators** (`1RM`, `Plate`, `Warmup`, `RPE`, `DOTS`, `Wilks`, `BMI`, `BF%`, `FFMI`, `TDEE`, `Protein`, `Water`) | GymMane (`tools_screen.dart`) / openGym (`calculators.js`) | Partial (Plate & Warmup inside active workout only) | Opt-In Module | Standalone `Tools` screen grouped cleanly: Strength / Body / Nutrition Targets. |
| **Rest-Day-Safe Streaks** | GymMane / openGym (`streak.ts`, `streak-rule.js`) | Missing | P1 Core | Planned rest days and deload weeks never break your streak. |
| **Monthly Challenges, Medals & Celebrations** | GymMane (`awards.dart`, `medal_shelf.dart`) / openGym (`challenges.js`, `prizes.js`) | Missing | Opt-In Module | Add **GymCoach-exclusive Form Medals** (e.g., *10 Sets ≥ 90 Form Score*, *Clean Depth Streak*). |
| **Monthly Recap Story & Year-in-Review ("Wrapped")** | GymMane (`recap_screen.dart`) / openGym (`wrapped.js`, `month-story.js`) | Missing | Opt-In Module | Include *"Form Score improved +9 pts on Back Squat this month!"* |
| **Shareable Workout Image Card & Transparent Sticker** | GymMane (`share_sheet.dart`, `sticker_screen.dart`) / openGym (`share-card.js`) | Partial (plain text share only) | P1 Core | Instagram Story / transparent PNG overlay with score ring & PR badges. |
| **Smart Training & Weigh-In Reminders** | GymMane (`train_reminder.dart`, `progress_reminder.dart`) / openGym (`checkin-reminder.js`) | Missing | P1 Core | Respects planned rest days & already-trained days. |

### Domain 7 — AI Coach v2

| Feature | Source | Current GymCoach Status | Production Priority | GymCoach Biomechanics Fusion Edge |
| :--- | :--- | :--- | :--- | :--- |
| **Guided Coach Intake + Multi-Turn Coach Chat** | openGym (`CoachIntake.jsx`, `CoachChat.jsx`) | Missing (1-shot modal buttons only) | P1 Core | Intake captures goals, limitations, schedule, AND `BodyProfile` anatomy. |
| **20 Closed Validated Plan/Routine/Programme Mutations** + `plan-hash` stale guard + Room `before` read + 1-tap Undo snapshot | openGym (`api/coach/core/validate.js`, `refine-changes.js`, `plan-hash.js`) | Partial (8 mid-workout `adapt` mutations only; no routine/programme mutation engine) | P1 Core | Same anti-hallucination safety boundary expanded from sets → whole training blocks. |
| **Previously Declined Suggestions Memory** | openGym (`api/coach/core/payload.js`) | Missing | P1 Core | Stops the coach from nagging with changes the athlete already rejected. |
| **Native Multi-Provider Adapters** (Anthropic, OpenAI, Gemini, DeepSeek, OpenRouter PKCE, LAN Ollama auto-discovery) | openGym (`api/coach/core/providers.js`, `openrouter-oauth.js`, `local-discovery.js`) | Partial (UI presets exist, HTTP client is OpenAI-compat only — breaks native Anthropic/Gemini!) | P0 Core | Fixes broken presets + enables true local private Ollama coaching. |
| **SSE Streaming + Flat JSON Schema Ladder (`json_schema → json_object → plain`) + `max_completion_tokens` fallback** | openGym (`AI_COACH.md`, `schemas.js`) | Missing (`response_format: json_object` only, non-streamed) | P1 Core | Keeps connections alive on thinking models (DeepSeek R1, o3, Gemini thinking) & prevents grammar crashes on Ollama. |
| **Per-Provider Encrypted Key Storage** (`EncryptedSharedPreferences`) | openGym (`coach-secrets.js`) | Missing (in-memory / `BuildConfig`) | P0 Core | Switching providers never wipes keys; zero plaintext keys on disk. |
| **Granular Consent Toggles (`records`, `measurements`, `health`) keyed per provider+host** | openGym (`coach-consent.js`) | Partial (`CoachConsentManifest` exists; single boolean only, no per-host re-prompt) | P1 Core | Changing endpoint/provider forces fresh consent automatically (Play Store + App Store compliance). |
| **Offline Copy-for-AI / Paste-Plan Bridge** | GymMane (`ai_plan_screen.dart`) | Shipped (`OfflinePlanBridge`) | P0 Core | Expand to also parse multi-day PPL/Upper-Lower splits + progression tags. |

### Domain 8 — Ecosystem, Integrations, Portability & Platform

| Feature | Source | Current GymCoach Status | Production Priority | GymCoach Biomechanics Fusion Edge |
| :--- | :--- | :--- | :--- | :--- |
| **Room SQLite + WAL + DataStore + EncryptedPrefs** | Production standard (replaces JSON blob) | Missing | P0 Core | Zero main-thread IO; crash-proof migrations; indexed history queries. |
| **15+ App Importers + Check-and-Choose Alias UI + Hevy Pro API** | GymMane (`workout_import.dart`, `exercise_match.dart`) / openGym (`import-apps.js`, `import-csv.js`, `import-hevy.js`, `import-choices.js`) | Partial (4 CSV formats, broken dates, no review UI) | P1 Core | Import Liftosaur JSON/CSV, Liftoff, StrongLifts 5×5, Fitbod, JEFIT, Lyfta, Anneal, Gravl, GymMane, openGym, Apple Health weight, Hevy API. |
| **Full ZIP Backup + Scheduled Auto-Backup + WebDAV Backup** | GymMane (`backup_zip.dart`, `auto_backup.dart`) / openGym (`WEBDAV_BACKUP.md`) | Partial (clipboard JSON copy only!) | P0 Core | Includes workouts, routines, `BodyProfile`, DTW templates, custom media, and form analyses. |
| **Full CSV Export, Strava `.fit` Export & PDF Report** | GymMane (`fit_export.dart`, `report_pdf.dart`) / openGym (`export-csv.js`) | Missing | Post-v1 | Portable spreadsheet history + shareable coach PDF report. |
| **Health Connect Bidirectional Sync** (workouts out; weight, sleep, RHR, HRV, steps, per-set HR in) | GymMane (`health_metrics.dart`, `heart_rate.dart`) / openGym (`health-connect.js`, `health-read.js`) | Missing | P1 Core | Correlate per-set HR spikes + HRV/sleep readiness with `velocityLossPct` & Form Score! |
| **Android Glance Home Screen Widgets & Quick Settings Tiles** | GymMane (`home_widget_bridge.dart`, `quick_tiles.dart`) / openGym (`widgets.js`, `widget-logger.js`) | Missing | P1 Core | Today's Workout widget, Streak/Readiness widget, Quick-Start/Live-Check tile. |
| **Feature `Modules` Toggle System** (`Settings → Modules`) | openGym (`modules.js`, `MODULES.md`) | Missing | P0 Core | Keeps UI calm for minimalists while shipping the full pro toolkit. |
| **Onboarding Flow + Interactive First-Run Tour** | GymMane (`onboarding_screen.dart`) / openGym (`MobileOnboarding.jsx`, `tour.js`) | Missing | P1 Core | Captures unit, height, training goal, module preset, and optional Body Scan in 60s. |
| **Units (`kg`/`lb`, `cm`/`in`), Light/Dark/AMOLED Themes & i18n Scaffolding** | GymMane (22 langs) / openGym (27 langs) | Missing (dark-only, `kg`-only, hardcoded English) | P0 Core | String resources + global unit formatter from M0 so adding languages later is painless. |
| **Wear OS Companion** (crown logging + wrist rest buzz + HR) | GymMane (`WEAR.md`) / openGym (`WEAR_OS.md`) | Missing | Post-v1 | Sync active session + live form cue summary to wrist. |
| **Self-Hosted Sync / Webhooks / Local MCP Server** | GymMane (`MCP.md`, `SELFHOST.md`) / openGym (`api/`, `mcp/`) | Missing | Post-v1 | Optional Pro cloud sync or local MCP export after Play Store v1.0. |

---

## 4. Explicit Non-Goals & Deferrals (Scope Protection)

To avoid turning GymCoach into an unfocused "everything app" that ships late and feels cluttered on the gym floor, **deliberately keep these out of v1.0**:

| Feature from Reference Repos | Source | Decision | Reason |
| :--- | :--- | :--- | :--- |
| **Full Nutrition / Calorie / Macro / Food Prep / Fasting / Water / Supplement Tracker** | GymMane (`nutrition_screen.dart`, `screens/nutrition/*`) | **Skip / Separate App** | Massive domain requiring food DBs, barcode scanning, and daily logging friction; dilutes GymCoach's strength + biomechanics identity. Keep only body weight + optional protein/water calculators in `Tools`. |
| **Thermal Recovery (Sauna / Cold Plunge / Breathwork / Blood Pressure)** | GymMane (`recovery_screen.dart`, `pressure_screen.dart`) | **Skip** | Orthogonal wellness niche; distracts from lifting progression and camera coaching. |
| **GPS Outdoor Route Tracking / GPX Import** | GymMane (`routes_screen.dart`, `gpx_file.dart`) | **Skip** | Belongs in Strava/Garmin; import completed cardio only via Health Connect. |
| **B2B Trainer Multi-Tenant Dashboard, OIDC & Invite Admin Panel** | openGym (`api/trainers/*`, `views/Trainer.jsx`, `views/Admin*.jsx`) | **Defer (Post-v1 / B2B)** | GymCoach v1 is a consumer local-first athlete app; cloud coach-client portals are a separate SaaS phase. |
| **Seasonal Decorations (Snowflakes, Advent Calendar, Halloween Themes)** | GymMane (`snow.dart`, `fairy_lights.dart`) / openGym (`seasonal/*`) | **Skip** | Visual gimmick that conflicts with GymCoach's "Athletic Precision" brand identity. |
| **Public Social Feed / Follower Graph / Leaderboards** | Hevy (benchmark) | **Skip** | Preserve local-first privacy; shareable workout cards/stickers cover social sharing cleanly. |
