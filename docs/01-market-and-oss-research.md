# 01 — Open-Source & Market Research Teardown

This document summarizes findings from analyzing two standout open-source gym trackers (**[InlitX/GymMane](https://github.com/InlitX/GymMane)** and **[DuarteSantos8/openGym](https://github.com/DuarteSantos8/openGym)**), the public-domain **[yuhonas/free-exercise-db](https://github.com/yuhonas/free-exercise-db)** exercise dataset, and top commercial benchmarks (**Hevy**, **Strong**, **RP Hypertrophy**) to define how **GymCoach** can become a top-1% AI gym coaching app.

---

## 1. Open-Source Tracker Teardowns

### A. [InlitX/GymMane](https://github.com/InlitX/GymMane)
- **Tech Stack:** Flutter / Dart (Android primary + Wear OS beta companion).
- **License:** **GPL-3.0** with an additional Section 7(b) attribution clause requiring derivative works to credit *"Based on GymMane by InlitX"*. Exercise media carries **CC BY-SA 4.0** (Everkinetic / Bryl Lim's Workout Guide); fonts use SIL OFL.
- **Privacy & Storage:** Strictly offline-first — declares **no `INTERNET` permission** in `AndroidManifest.xml`. All data stays locally on-device with `.sqlite` / `.zip` backups, CSV export, and importers for **15+ apps** (Hevy, Strong, FitNotes, JEFIT, Lyfta, Fitbod, Liftosaur, StrongLifts, openGym, etc.).
- **Key Features & Code-Level Ideas Worth Adopting (Conceptually):**
  - **RPE-Adjusted e1RM Table & Unilateral L/R Tracking:** Empirical `1..12 reps × RPE 6..10` lookup table with Epley fallback, per-side `left`/`right` reps (`min(L, R)` governs progression), and paired dumbbell `2×` tonnage.
  - **Multi-Gym Equipment Profiles (`GymPlace`):** Stores per-location equipment sets, bar weight, exact plate inventory, and owned dumbbell pairs.
  - **Compact Progression State Machine:** Named schemes (`linear`, `double`, `volume`, `amrap`, `5/3/1 wave`), set schemes (`straight`, `topSet`, `pyramid`), and RPE ceiling (`7.0..9.5`).
  - **3-Channel Android Rest Timer Alarms:** Separate `loud` (`USAGE_ALARM` + `fullScreenIntent`), `quiet`, and `vibrate` notification channels with headphone awareness; process-death-resilient `restEndsAt` / `restFrozen` timestamps.
  - **Fuzzy Exercise Matcher & Declarative Multi-Format Importer:** Synonym expansion (`ohp`, `rdl`, `db`, `bb`), modifier stripping, equipment/muscle hints, and declarative column-mapping tables.
  - **Zero-API Offline "Copy-for-AI / Paste-Plan" Bridge:** Exports a compact exercise/equipment prompt so offline users can generate a routine in any external AI chat and paste it back into the app.
  - **Interactive Muscle Map, Analytics & Wear OS Companion (Beta):** Front/back map, rep-range PRs, body tracking, monthly cards, and wrist crown logging.
  - **Secondary Modules (Beta):** Offline nutrition/macro/water/supplement tracking & thermal/breathwork timers (*keep out of GymCoach v1 to preserve focus*).

### B. [DuarteSantos8/openGym](https://github.com/DuarteSantos8/openGym)
- **Tech Stack:** React + Vite + Capacitor (Android APK & iOS/Apple Watch apps) with optional **Node.js + Nginx + Docker Compose** self-hosted sync backend.
- **License:** **AGPL-3.0** (copyleft including network/SaaS use).
- **Storage & Auth:** Local JSON/flat-file state with field-level sync conflict resolution; **Passkeys / WebAuthn** (Face ID, Touch ID, fingerprint) for passwordless login on self-hosted instances; one-tap imports from Strong, Hevy, FitNotes, and Apple Health; JSON export.
- **Key Features & Code-Level Ideas Worth Adopting (Conceptually):**
  - **Pure History-Derived Progression (12 Named Policies):** Derives next-session targets strictly from workout history (`off`, `linear`, `greyskull`, `double`, `steady`, `triple`, `undulating`, `density`, `ladder`, `time`, `wendler`, `accumulation`) with auditable `why` strings, grid-aware `addStep` stepping, and warm-up exclusion.
  - **Exponential Half-Life + ACWR Muscle Fatigue Model:** Tracks effective hard sets (capped 12/session, secondary `0.4×`, RIR floor `0.3`), scaled by `Acute(7d):Chronic(28d)` ratio clamped `[0.5, 2.0]` (novice anchor `4 sets/wk`), decaying with muscle-specific half-lives (`24h` / `30h` / `48h`).
  - **Quarter-Unit DP Plate Solver & Smart Auto-Warmup Ramp:** Exact integer math (`Q = 4`) with greedy-then-DP fallback for uneven home-gym inventories; compound/isolation warmup ramps snapped **down** to loadable plates with relative `%` tags that auto-reramp on working-weight changes.
  - **Scheduled + Reactive Auto-Deload Cycle:** Configurable `4..12 week` cadence plus auto-trigger on 14d e1RM dip + readiness (min 3-week gap); deload cuts sets to `60%` and stamps `noProg` so progression isn't penalized.
  - **Structural Balance Ratios:** Agonist/antagonist lift ratios using stamped session bodyweight for weighted/assisted movements.
  - **5-Task Validated AI Coach + Live Mid-Workout `adapt`:** Strict allowlist payload builder with consent-screen parity, flat JSON Schema (Ollama/llama.cpp friendly), multi-provider adapter (DeepSeek/OpenAI/Anthropic/Gemini/OpenRouter/LAN Ollama), single automated error-feedback repair round, and closed-set mid-workout `adapt` mutations that never touch logged sets or the underlying routine (with stale-check protection).

---

## 2. Commercial Benchmark Matrix

| Capability | Hevy | Strong | RP Hypertrophy | **GymCoach (Target)** |
| :--- | :--- | :--- | :--- | :--- |
| **Core Positioning** | Social logbook & analytics | Minimalist fast logbook | Science-based auto-regulating coach | **Biomechanics + Logbook AI Coach** |
| **Set Logging Friction** | Very low (previous ghosts) | Lowest in class | Low (guided prescription) | **Very low** + 1-tap Form Check per set |
| **Progressive Overload** | Manual history; Pro Trainer | Manual history only | **Automated** via RIR, pump & soreness | **Form-Gated** (Load × Reps × RIR × Form Score) |
| **RPE / RIR Tracking** | Customizable fields | Basic / notes | Core weekly progression driver | Native RPE/RIR + **Velocity-Loss RIR assist** |
| **Rest Timer** | Auto-start, background, watch | Reliable background | Standard built-in | Foreground-service timer + voice cues |
| **Muscle Map / Landmarks** | Summary charts | Basic charts | **MEV / MRV volume landmarks** | Interactive volume & recovery map + MEV/MAV/MRV |
| **On-Device Form Analysis** | None | None | None | **30 fps MediaPipe / RTMPose + 3D angles + DTW** |
| **Body Proportion Calibration** | None | None | None | **One-Time Body Scan** (femur/torso thresholds) |
| **Verified AI Coaching** | Limited | None | Rule-based only | **DeepSeek + `CoachValidator` (zero hallucinated stats)** |
| **Offline-First & Ownership** | Cloud-first | Cloud-first | Web/Cloud-first | **Offline-first Room DB** + full backup/import |

### Key Takeaway
- **Strong & Hevy prove** that speed, pre-filled previous sets, reliable background rest timers, and painless imports decide whether a lifter actually keeps using the app on the gym floor.
- **RP Hypertrophy proves** that lifters will pay a premium for **auto-regulation** — removing the guesswork of *"How much weight/reps/sets should I do today?"*.
- **Neither category can actually see you lift.** None of them know whether your squat "PR" was two inches high with caving knees and shooting hips.

---

## 3. Licensing & Ownership Note

> [!NOTE]
> The repository owner confirmed ownership of **[InlitX/GymMane](https://github.com/InlitX/GymMane)**, **[DuarteSantos8/openGym](https://github.com/DuarteSantos8/openGym)**, and **GymCoach**, so direct algorithm, lookup-table, and architecture porting into GymCoach is permitted. Keep third-party exercise media/font licenses documented individually before public store distribution.

- **Seed Exercise Database (for scaling 48 → 800+ lifts):** **[yuhonas/free-exercise-db](https://github.com/yuhonas/free-exercise-db)** (**The Unlicense** / public domain).
- **Shipped Rogue Fusion:** GymCoach now directly integrates the ported GymMane + openGym engines inside `android/app/src/main/java/com/evertrail/gymcoach/tracker/` and `llm/MidWorkoutAdaptEngine.kt`.

---

## 4. GymCoach's Category-Defining Moat

GymCoach already has production-grade Kotlin building blocks in `android/app/src/main/java/com/evertrail/gymcoach/` (as of `HEAD = 26dc5fc`):
- **On-device 30 fps pose inference** (`MediaPipePoseBackend`, `RtmPoseOnnxBackend`) with 2D + 3D world landmarks, selectable `AnalysisQuality` (`FAST` 480p/20fps, `BALANCED` 720p/30fps, `HIGH` 1080p/30fps), and automatic GPU crash circuit breaker.
- **Biomechanical scoring & calibration** (`CalibrateAndIdentify`, `CleaningAndAngles`, `Motion`, `MetricsAndScoring`, `Exercises`) with yaw-compensated 3D/2D selection, adaptive SavGol smoothing (`adaptiveSmoothWindow`), signed push-up body line deviation (`signedBodyLineDevDeg`), per-rep walk-in baseline (`baselineAt`), `TrainingStyle` (`CONTROLLED`/"Hypertrophy", `BALANCED`, `EXPLOSIVE`), and honest `not_measured` occlusion reporting.
- **Intra-set fatigue signals already computed** (`SetSummary.velocityLossPct` and `SetSummary.scoreTrendDelta` in `MetricsAndScoring.kt`, serialized via `WorkoutResult.toJson()` and rendered in `SetAnalysisScreen.kt`).
- **One-Time Body Scan** (`BodyScanProcessor`, `BodyProfile`) adjusting thresholds for individual femur/torso ratios.
- **Custom Exercises via Asymmetric Sakoe-Chiba DTW** (`TemplateExtractor`, `DtwAligner`, `ReferenceTemplate.turningPointIdx`) from a single clean reference clip.
- **Anti-hallucination AI Coach** (`LlmCoachClient`, `CoachValidator`) sending only ~2–5 KB structured JSON summaries to DeepSeek while raw video stays on the phone.

For the full code-level mapping of OSS algorithms into these Kotlin modules, see **[04-oss-code-ideas-and-integration.md](file:///Users/krish/Developer/tennis-engine/docs/04-oss-code-ideas-and-integration.md)**.

### Three Differentiators No Existing Tracker Offers
1. **Form-Gated Progressive Overload:** Instead of blindly telling a lifter to add 5 kg after hitting 3×8, GymCoach gates progression on **technique quality**:
   - Hit rep target + RIR target **AND** Form Score ≥ 80 → **Increase load** (e.g., +2.5 kg / +5 lb).
   - Hit rep target **BUT** Form Score < 75 (e.g., depth shallow or torso swing) → **Hold load, assign the exact top cue & tempo drill**.
2. **Camera-Assisted Velocity-Loss RIR (Zero Extra Hardware):** Using the already-computed `SetSummary.velocityLossPct` (derived from rep peak/average concentric speed in `MetricsAndScoring.kt`), GymCoach can estimate intra-set velocity drop (e.g., 10–20% loss ≈ 3–4 RIR; 30–40% loss ≈ 1–2 RIR) to validate subjective RIR logging without requiring a \$300 barbell tracker.
3. **Biomechanics-Aware Mid-Workout `adapt`:** Real-time session adaptation triggered by objective form decay (`scoreTrendDelta`) and velocity drop (`velocityLossPct`) — proposing safe, bounded mutations (e.g., `-10%` load on remaining sets or swap to a tempo variation) while never altering completed sets or the saved routine.
