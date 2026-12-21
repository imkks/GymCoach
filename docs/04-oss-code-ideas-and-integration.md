# 04 — Open-Source Code Ideas & GymCoach Rogue Fusion Blueprint

This document captures concrete, code-level engineering patterns from **[InlitX/GymMane](https://github.com/InlitX/GymMane)** and **[DuarteSantos8/openGym](https://github.com/DuarteSantos8/openGym)** — all user-owned repositories — and records how they have been directly ported and fused into **GymCoach's native Android Jetpack Compose app** under `android/app/src/main/java/com/evertrail/gymcoach/`.

> [!TIP]
> **Shipped in Rogue Fusion:** Core tracker models/persistence (`tracker/WorkoutModels.kt`, `ExerciseCatalog.kt`, `WorkoutStore.kt`), all fusion engines (`tracker/TrainingEngines.kt`), the `CoachValidator` whitelist fix, 1-round repair in `LlmCoachClient.kt`, live mid-workout `adapt` (`llm/MidWorkoutAdaptEngine.kt`), the 5-tab UI with `TrainScreen.kt`, `ProgressScreen.kt`, `ActiveWorkoutDock`, and `TrainingEnginesTest.kt` are now implemented in `android/`.

---

## 1. Current GymCoach `HEAD (26dc5fc)` Baseline & Immediate Hooks

GymCoach already ships several biomechanics capabilities beyond what initial planning docs assumed:

| Capability | Existing Kotlin Location | Notes |
| :--- | :--- | :--- |
| `TrainingStyle` (`CONTROLLED` / "Hypertrophy", `BALANCED`, `EXPLOSIVE`) | `trainer/Schema.kt`, `trainer/Exercises.kt` (`applyTrainingStyle`) | Adjusts tempo/control expectations per style |
| `AnalysisQuality` (`FAST` 480p/20fps, `BALANCED` 720p/30fps, `HIGH` 1080p/30fps) | `trainer/Schema.kt`, `ui/screens/ProfileEngineLabScreen.kt` | User-selectable speed vs. fidelity tier |
| `SetSummary.velocityLossPct` & `SetSummary.scoreTrendDelta` | `trainer/MetricsAndScoring.kt`, `trainer/Schema.kt` (`toJson()`), `ui/screens/SetAnalysisScreen.kt` | Already computed and serialized as `velocity_loss_pct` and `score_trend_delta` |
| Yaw-compensated 3D vs. 2D angle mode selection | `trainer/CalibrateAndIdentify.kt`, `trainer/MetricsAndScoring.kt` | Records `angleMode` and `cameraYawErrorDeg` |
| Adaptive SavGol smoothing window | `trainer/CleaningAndAngles.kt` (`adaptiveSmoothWindow`) | Scales smoothing kernel to clip `fps` |
| Signed push-up body line deviation | `trainer/CleaningAndAngles.kt` (`signedBodyLineDevDeg`), `trainer/Exercises.kt` | Separates hip sag (positive) vs. piking (negative) |
| Per-rep walk-in baseline | `trainer/MetricsAndScoring.kt` (`baselineAt`) | Anchors `lean`/`hipX`/`elbowRel`/`ankle` at rep start (`t0`) to ignore walk-in/pickup drift |
| Asymmetric DTW turning point | `reference/ReferenceTemplate.kt` (`turningPointIdx`), `TemplateExtractor.kt`, `DtwAligner.kt` | Preserves eccentric/concentric timing asymmetry |
| Re-run last analyzed video | `MainActivity.kt` (`lastVideoUri`, `onRerunLastVideo`) | Lets users test new `TrainingStyle`/`AnalysisQuality` settings on the same clip |

### Immediate Codebase Gap Found
In `llm/CoachValidator.kt`, `collectMeasuredNumbers()` currently indexes only:
- `set.score` and `set.n_reps`
- `reps[].score`, `reps[].metrics.*`, and `reps[].checklist[].value`

It does **not** yet add `set.velocity_loss_pct`, `set.score_trend_delta`, or top-level `camera_yaw_error_deg` to the verified number pool. If the LLM cites any of those numbers in `evidence`, `CoachValidator.validate()` will falsely flag `"number not in report"`.
- **Quick Fix (Phase 1):** add `set.velocity_loss_pct`, `set.score_trend_delta`, and top-level `camera_yaw_error_deg` to `collectMeasuredNumbers()` in `llm/CoachValidator.kt`.

---

## 2. Gym-Floor Logging & Equipment Intelligence

### A. RPE-Adjusted e1RM & Unilateral L/R Tracking
*Concept source: `GymMane/lib/models/workout.dart`, `GymMane/lib/models/live_session.dart`, and `openGym/frontend/src/lib/progression.ts`*

- **RPE-Adjusted e1RM Table:** When a lifter logs RPE (`6.0..10.0` in `0.5` steps) on a `1..12` rep set, look up the empirical %1RM cell and compute `e1RM = weight / pct(reps, rpe)`. Fall back to Epley `weight * (1 + reps / 30.0)` when RPE is omitted or `reps > 12`.
- **Unilateral Per-Side Tracking:** Store `leftReps` and `rightReps` separately with a `halfLogged` UI state so a lifter can finish one side before recording the other.
  - **Rule 1:** `weakReps = min(leftReps, rightReps)` drives progression (prevents widening L/R asymmetries).
  - **Rule 2:** Epley/e1RM always uses single-side reps, never the summed L+R total (mirrors `openGym`'s `perSide ? reps / 2 : reps` split).
  - **Rule 3:** When validating AI-prescribed unilateral reps, enforce even totals if stored as combined reps (or explicit per-side target).
- **Paired Dumbbell Volume:** Add `isPairedDumbbell` flag so tonnage multiplies by `2×` when a user logs per-hand dumbbell weight.
- **Routine-Slot-Preserving Swaps:** Store `swappedFromExerciseId` and `routineSlotIndex` on `WORKOUT_EXERCISE` when swapping mid-workout (e.g., bench press taken → dumbbell press) without mutating the saved routine template.
- **Process-Death-Resilient Rest Timer:** Persist `restEndsAtEpochMs` and `restFrozenRemainingSec` (when paused) instead of relying solely on an in-memory countdown tick, so app kill or OS reclaim recovers the exact remaining rest time.

### B. Multi-Gym Equipment Profiles (`GymPlace`) & Quarter-Unit DP Plate Solver
*Concept source: `GymMane/lib/models/place.dart`, `openGym/frontend/src/lib/plates.ts`, `openGym/frontend/src/lib/progression.ts`*

- **`GymPlace` Entity:** Model each training location (Commercial Gym, Home Rack, Hotel Dumbbells, Bodyweight Park) with:
  - Allowed `equipment` set (filters exercise library + constrains AI Coach proposals)
  - `barWeightKg` (e.g., `20.0`, `15.0`, or `45 lb`)
  - Exact `plateInventory` (`plateWeight -> pairCount`)
  - `ownedDumbbells` sorted list (snaps dumbbell progression to actually owned pairs)
- **Quarter-Unit Exact Plate Solver (`PlateSolver.kt`):**
  - Perform all arithmetic in **integer quarter-units (`Q = 4`)** so `0.25`, `0.5`, `1.25`, and `2.5` are exact integers with zero floating-point drift.
  - Run a fast **heaviest-first greedy pass** first.
  - If greedy fails or uses excessive small plates on an uneven home-gym inventory, fall back to **dynamic programming (`dp[sum]`)** minimizing total plate count per side.
- **Grid-Aware Load Stepping (`addStep`):**
  - Before snapping a incremented weight to the exercise's increment grid, check whether the current weight already sits on that grid.
  - If on grid → snap sum cleanly (`61.25 + 1.25 = 62.5`).
  - If off grid (e.g., sled or machine logged as `397 lb` with a `10 lb` step) → add the raw step (`407 lb`) instead of silently warping it to `410 lb`.

### C. Smart Auto-Warmup Ramp Engine
*Concept source: `openGym/frontend/src/lib/warmup-ramp.js`*

- Generate whiteboard-style warm-up rungs from working weight + compound/isolation flag (e.g., compound ≥ `60 kg`: `bar × 10, 40% × 5, 60% × 3, 80% × 1`; lighter compounds/isolations use fewer rungs).
- Snap every calculated rung **down** to the nearest loadable weight using the active `GymPlace` plate/dumbbell inventory.
- Deduplicate consecutive rungs that round to the same load (keeps warm-ups crisp on light weights).
- Store **relative tags** (`warmupPct`, `isBareBar`) on warm-up sets so they **auto-reramp** whenever the working weight changes.
- Filter warm-up sets consistently out of PR detection, progression grading, stall counts, and fatigue volume.

### D. 3-Channel Android Rest Timer Alarms
*Concept source: `GymMane/lib/services/rest_alarm.dart`*

Create three distinct Android `NotificationChannel`s so athletes can choose alert intensity without editing OS settings mid-workout:
1. **`rest_loud`:** `AudioAttributes.USAGE_ALARM` + `fullScreenIntent` for screen-off basement gyms (with optional headphone-aware routing).
2. **`rest_quiet`:** standard subtle chime/notification banner.
3. **`rest_vibrate`:** silent audio with custom haptic vibration pattern.

Pair with `RestTimerService` (`ForegroundService` + `AlarmManager` fallback for strict OEM Doze policies).

---

## 3. Pure-Function Progression, Fatigue & Auto-Deload Engines

### A. Pure History-Derived Progression Engine (`ProgressionEngine.kt`)
*Concept source: `openGym/frontend/src/lib/progression.ts`, `GymMane/lib/models/progression.dart`*

- **Design invariant:** Compute every next-session prescription as a **pure function of logged workout history** — no stored mutable stall counters that drift when a user edits a typo, deletes a workout, or changes a progression rule.
- **Strict session reading:**
  - Warm-up rows are always excluded.
  - Only the **prescribed** number of working sets determines pass/fail (an extra light back-off or drop set taken short of target reps must not falsely trigger a stall).
  - Unchecked sets or fewer sets than prescribed count as misses.
  - Honour `noProg = true` / `isDeload = true` sessions so deload weeks never trigger regression or failure streaks.
- **Supported Named Policies:**
  - `OFF`, `LINEAR`, `GREYSKULL` (AMRAP final set, double step on 2× target, single-miss 10% reset), `DOUBLE` (rep range → +load), `TRIPLE` (reps → add set → +load), `STEADY` (1 rep/session across all sets), `RPE_CEILING` (caps load jumps using RPE `7.0..9.5`), `WAVE_531` (percentage waves on training max).
- **Auditable `why` String:** Every suggested target returns a plain-language reason (e.g., *"Hit 3×8 @ RIR 2 with Form Score 86 → +2.5 kg"*).
- **GymCoach Signature Overlay (Form-Gated + Velocity-Loss):**
  - If reps/RIR hit target AND (`linkedFormScore == null || linkedFormScore >= 80`) AND `velocityLossPct` is within style bounds → **advance load**.
  - If `linkedFormScore` is `65..79` → **hold load** and attach top biomechanical cue (`summary.fixFirst`).
  - If `linkedFormScore < 65` → **hold or -5% load** and prescribe a tempo/pause drill matched to `TrainingStyle`.

### B. Exponential Half-Life + ACWR Muscle Fatigue Model (`MuscleFatigueEngine.kt`)
*Concept source: `openGym/frontend/src/lib/recovery.ts`*

- Measure fatigue in **effective hard sets** (not raw tonnage):
  - Cap contribution at **12 effective sets per muscle per session** (diminishing-returns plateau).
  - Weight secondary/synergist muscles at **`0.4×`**.
  - Scale effort by RIR with a **floor of `0.3`** (far-from-failure sets still contribute minor fatigue).
- Modulate fatigue by **Acute (7d) : Chronic (28d weekly avg) Workload Ratio**:
  - `ACWR = clamp(acute7d / max(chronic28dWeeklyAvg, 4.0), 0.5, 2.0)`
  - Novice anchor of `4.0 sets/wk` avoids wild spikes during a lifter's first weeks and naturally models the **repeated-bout effect**.
- Apply **exponential half-life decay** per muscle (`0.5^(ageHours / halfLifeHours)`):
  - **24 h half-life:** delts, biceps, triceps, forearms, abs, tibialis
  - **30 h half-life:** chest, lats, upper back, traps
  - **48 h half-life:** quads, hamstrings, glutes, lower back, adductors, calves
- **Status thresholds:** `< 0.25` **Ready**, `0.25–0.50` **Recovering**, `> 0.50` **Fatigued**.
- **GymCoach Upgrade:** Increase a set's effective fatigue multiplier when linked form analysis reports high `velocityLossPct` (e.g., `> 35%`) or sharp negative `scoreTrendDelta` (technique breakdown under fatigue).

### C. Scheduled + Reactive Auto-Deload Cycle (`DeloadEngine.kt`)
*Concept source: `openGym/frontend/src/lib/deload-cycle.js`*

- **Scheduled mode:** every `4..12` weeks with 1-tap `Shift +1 week` and `Skip`.
- **Reactive auto-trigger:** compares last 14d vs. prior 14d e1RM alongside optional daily readiness check-in (`sleep`, `energy`, `strain`), gated by a **minimum 3-week cooldown** since the last deload.
- **Execution:** deload week cuts work sets to **`60%`** (`DELOAD_SET_SHARE = 0.6`), holds working load, and tags sessions `isDeload = true` + `noProg = true` so progression rules stay untouched.
- **GymCoach Upgrade:** Feed objective biomechanical decline (e.g., `scoreTrendDelta < -8` across 2+ consecutive sessions, or rising `velocityLossPct` at the same weight) as an early neuromuscular fatigue deload signal.

### D. Structural Balance + `BodyProfile` Calibration (`StructuralBalanceEngine.kt`)
*Concept source: `openGym/frontend/src/lib/structuralBalance.js`*

- Evaluate agonist/antagonist and kinetic-chain ratios (e.g., push vs. pull, quad vs. posterior chain) using best e1RM.
- For bodyweight-loaded movements (weighted dips, pull-ups, assisted machines), use the **stamped `WorkoutSession.bodyweightKg`** (adding external load or subtracting machine assistance) so body-mass changes never corrupt historical comparisons.
- **GymCoach Upgrade:** Contextualize expected ratios with `profile/BodyProfile.kt` (`thigh/torso`, `upperArm/forearm`, `shoulderWidth/torso`) so long-femur squatters aren't falsely flagged for a lower squat-to-deadlift ratio.

---

## 4. AI Coach Contract, Validation Gate & Live Mid-Workout `adapt`

### A. 5-Task Allowlist Payload Builder & Consent Parity
*Concept source: `openGym/api/coach/core/payload.js`, `openGym/api/coach/core/system-prompt.js`, `openGym/docs/AI_COACH.md`*

Extend `llm/LlmCoachClient.kt` from single-set analysis to a unified **5-task contract**: `FORM_SET` (live today), `ADAPT`, `DEBRIEF`, `REVIEW`, and `ASK_PLAN`.

Key security and reliability invariants:
1. **Strict Allowlist Construction:** Copy every outbound field explicitly by name (never serialize raw DB entities wholesale). Cap free-text lengths, set counts, and total payload size (`FULL_DETAIL_SESSIONS = 3` in full; older sessions in the window summarized as one compact line per exercise).
2. **Consent Manifest Parity:** Generate the user-facing AI Data Consent screen from the exact same `CoachDataCategory` enum/manifest that the payload builder reads — impossible for the consent UI to drift from what actually leaves the phone.
3. **Opaque Local Pseudonym:** Send a random per-install 16-char local handle instead of email, display name, or user ID.
4. **Prefix-Cache-Friendly Static System Prompt:** Keep the system prompt short and immutable across requests/providers so prompt caching cuts latency and token cost.
5. **Previously Declined Memory:** Include a compact list of up to 15 recently rejected proposal types/reasons (excluding same-day `adapt` rejections) so the coach doesn't nag with the same rejected change.

### B. Multi-Provider Adapter, Flat JSON Schema & Repair Round
*Concept source: `openGym/api/coach/core/schemas.js`, `openGym/api/coach/core/validate.js`, `openGym/docs/AI_COACH.md`*

- **Provider Support (BYOK + Pro Proxy):** DeepSeek, OpenAI, Anthropic, Gemini, OpenRouter (PKCE), and OpenAI-compatible LAN servers (Ollama / LM Studio) — with configurable `max_tokens` (essential for reasoning models).
- **Flat JSON Schema Design:** Keep all response schemas flat — avoid `$ref`, `anyOf`, `oneOf`, and nested unconstrained maps (llama.cpp / Ollama grammar samplers choke on those). Use explicit keys with sentinel values (e.g., weekday keys `"0".."6"` using `"rest"` for off days).
- **Fallback Ladder:** `json_schema` (strict) → `json_object` → plain text + fence-stripping parser (`CoachValidator.parseReport`).
- **Single Automated Repair Round:** Instead of throwing on the first validation failure, collect **all** validation errors verbatim (`errors[]`), include exact received values and allowed IDs/ranges, and run **one** temperature-0 repair request feeding the error list back to the model.
- **Anti-Drift `before` Snapshots & Safety Rules:**
  - Read `before` values directly from local Room state (never trust the LLM's echo of current sets/reps).
  - Never allow creating/assigning a starting weight above the lifter's actual recorded max for that exercise.
  - Validate every cited ID against the local exercise library (with zero-padded string tolerance so `24` resolves safely to `"0024"`).
  - Reject reserved keys (`__proto__`, `constructor`, `prototype`) and cap changes per review.

### C. Live Mid-Workout `adapt` Mode (GymCoach Superpower)
*Concept source: `openGym/frontend/src/lib/coach-context.js`, `coach-adapt.js`, `openGym/api/coach/core/validate.js` (`validateAdapt`)*

When a lifter taps **"Adapt Session"** mid-workout (reasons: `pain`, `busy`, `short`, `great`, `tired`, `form_drop`, `other`), send only compact numeric active-session state (`todayForCoach`) — zero notes/media.

- **Closed Mutation Set (max 6 changes/proposal, max 1 change/exercise):**
  `swap`, `sets`, `reps`, `weight` (bounded `-50%` to `+10%`), `add`, `skip`, `move` (`next` | `last`), `rest` (`0..600 s`).
- **Hard Safety Invariants:**
  - **Never** modify already-completed sets.
  - **Never** modify the saved routine template behind the session.
  - **Always** bind each change to both `(entryIndex, exerciseId)` and run a **staleness check (`markAdaptStale`)** before apply — if the lifter kept logging sets while the AI request was in flight, flag the stale change instead of overwriting their work.
- **GymCoach Differentiator:** Enrich `todayForCoach` entries with live biomechanics from attached `FORM_ANALYSIS` rows: `score`, `velocityLossPct`, `scoreTrendDelta`, `repeated.label`, and `notMeasured`.
  - *Example:* *"Squat reps 4–6 dropped 7 cm in depth and `velocity_loss_pct` hit 34% → propose `weight: -10%` on the 2 remaining working sets, or `swap` to paused goblet squat."*

### D. Zero-API Offline "Copy-for-AI / Paste-Plan" Bridge
*Concept source: `GymMane/lib/screens/ai_plan_screen.dart`*

For free/offline users who want zero network calls or have no API key:
1. Export a compact plain-text prompt listing their `GymPlace` equipment and exercise names.
2. User pastes into any external AI chat (ChatGPT, Claude, Gemini).
3. User pastes the reply back (or imports `.txt`/`.json`) into GymCoach, where `ExerciseFuzzyMatcher` maps every name to the local Room library and flags any unrecognized items.

---

## 5. Zero-Friction Migration: Fuzzy Exercise Matcher & Multi-Format Importer

*Concept source: `GymMane/lib/services/exercise_match.dart`, `GymMane/lib/services/workout_import.dart`*

- **Fuzzy Matcher Pipeline (`ExerciseFuzzyMatcher.kt`):**
  1. Lowercase, strip punctuation, normalize whitespace.
  2. Expand domain synonyms (`ohp` → `overhead press`, `rdl` → `romanian deadlift`, `db` → `dumbbell`, `bb` → `barbell`, `kb` → `kettlebell`, `bw` → `bodyweight`, `ez` → `ez bar`).
  3. Strip non-essential modifiers (`seated`/`standing` handled gently, tempo/grip tags extracted).
  4. Score candidate matches using token overlap + **equipment compatibility check** + optional **primary muscle hint** tie-breaker.
- **Declarative Multi-Format CSV Importer (`MultiFormatCsvImporter.kt`):**
  - Define a declarative column-mapping table (header fingerprint → column roles: date, workout name, exercise, set type, weight, reps, duration, RPE/RIR, notes, unit) supporting **15+ formats**: Hevy, Strong, FitNotes, Lyfta, JEFIT, Fitbod, StrongLifts, Liftosaur, openGym, and generic CSV.
  - Detect kg/lb automatically per file header, route unrecognized exercise names through `ExerciseFuzzyMatcher` with a quick manual review sheet before committing to Room.

---

## 6. Kotlin Module Integration Matrix

| Engineering Idea | Source Concept (No Code Copied) | Target GymCoach Package / Class | Target Phase |
| :--- | :--- | :--- | :--- |
| Verify `velocity_loss_pct`, `score_trend_delta`, `camera_yaw_error_deg` | GymCoach `26dc5fc` audit | `llm/CoachValidator.kt` | Phase 1 |
| `GymPlace` equipment/plate/dumbbell profiles | `GymMane` `place.dart` | `data/db/` (`GymPlaceEntity`, `GymPlaceDao`) | Phase 1 |
| Quarter-unit DP plate solver + grid-aware `addStep` | `openGym` `plates.ts`, `progression.ts` | `domain/equipment/PlateSolver.kt` | Phase 1 |
| Smart auto-warmup ramp (auto-reramp tags) | `openGym` `warmup-ramp.js` | `domain/equipment/WarmupRampEngine.kt` | Phase 1 |
| Unilateral L/R reps, paired DB `2×`, slot-safe swap | `GymMane` `workout.dart`, `live_session.dart` | `data/db/` (`WorkoutExerciseEntity`, `WorkoutSetEntity`) | Phase 1 |
| Process-death-safe timer + 3-channel alarms | `GymMane` `rest_alarm.dart`, `live_session.dart` | `data/service/RestTimerService.kt` | Phase 1 |
| Pure history-derived `ProgressionEngine` + Form/VBT gate | `openGym` `progression.ts`, `GymMane` `progression.dart` | `domain/progression/ProgressionEngine.kt` | Phase 2 |
| Exponential half-life + ACWR fatigue model | `openGym` `recovery.ts` | `domain/recovery/MuscleFatigueEngine.kt` | Phase 2 |
| Scheduled + reactive auto-deload (`noProg`) | `openGym` `deload-cycle.js` | `domain/recovery/DeloadEngine.kt` | Phase 2 |
| Structural balance + `BodyProfile` calibration | `openGym` `structuralBalance.js` | `domain/recovery/StructuralBalanceEngine.kt` | Phase 2 |
| 5-task allowlist payload + Consent Manifest parity | `openGym` `payload.js`, `AI_COACH.md` | `llm/CoachPayloadBuilder.kt`, `CoachConsentManifest.kt` | Phase 2 |
| Live Mid-Workout `adapt` + stale check | `openGym` `coach-adapt.js`, `validate.js` | `llm/AdaptValidator.kt`, `domain/coach/SessionAdaptManager.kt` | Phase 2 |
| Offline Copy-for-AI / Paste-Plan bridge | `GymMane` `ai_plan_screen.dart` | `ui/screens/coach/OfflinePlanBridgeSheet.kt` | Phase 2 |
| Fuzzy matcher + 15-format CSV importer | `GymMane` `exercise_match.dart`, `workout_import.dart` | `domain/importer/ExerciseFuzzyMatcher.kt`, `MultiFormatCsvImporter.kt` | Phase 2 |
| Multi-provider BYOK + flat JSON Schema + repair round | `openGym` `schemas.js`, `validate.js`, `AI_COACH.md` | `llm/LlmCoachClient.kt` | Phase 3 |
