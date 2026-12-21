# 03 — Production Roadmap, Risks & Quality Gates

This phased roadmap takes **GymCoach** from its shipped **Rogue Fusion** build (on-device biomechanics + live workout logger + 48-lift catalog + `GymPlace` + DP Plate Solver + Auto-Warmups + Form-Gated Progression + Half-Life/ACWR Muscle Readiness Map + Structural Balance + Mid-Workout `adapt` + CSV Importer + Offline AI Plan Bridge) toward full Play Store production. See **[04-oss-code-ideas-and-integration.md](file:///Users/krish/Developer/tennis-engine/docs/04-oss-code-ideas-and-integration.md)** for the shipped architecture details.

---

## 1. Phased Delivery Roadmap

### Phase 1 — Core Gym Tracker Foundation (MVP Logger + Form Link)
*Goal: Make GymCoach genuinely usable as your daily gym tracker replacing Strong/Hevy, with form checking built right into every set.*

**Deliverables:**
- Add **Room (SQLite)** database + migrations + repository layer, including **`GymPlace`** equipment/plate/dumbbell profiles (migrate `BodyProfileStore`, `ReferenceTemplateStore`, and `recentSets` history into Room).
- Bundle **800+ offline exercises** seeded from `yuhonas/free-exercise-db` JSON (mapping GymCoach's 10 existing `Exercises.kt` presets to matching canonical exercise IDs).
- Quick **`CoachValidator.kt` fix:** whitelist `set.velocity_loss_pct`, `set.score_trend_delta`, and top-level `camera_yaw_error_deg` in `collectMeasuredNumbers()`.
- Build **Routine Builder** (create/edit/reorder routines, default sets/reps/RIR/rest, supersets).
- Build **Active Workout Logger** screen with:
  - Pre-filled previous set ghosts (`weight × reps @ RIR`)
  - Set types (`Warmup`, `Working`, `Top`, `Back-off`, `Drop`, `Failure`), **unilateral L/R reps**, paired DB `2×`, and **slot-safe mid-workout swap**
  - **Quarter-unit (`Q = 4`) greedy-then-DP Plate Calculator** bottom sheet + **Auto-Warmup Ramp** (auto-reramping on weight change)
  - Persistent minimized **Active Workout Bar** above bottom navigation
  - Sticky per-exercise notes
- Build **3-Channel `RestTimerService`** (`rest_loud` `USAGE_ALARM`, `rest_quiet`, `rest_vibrate`, headphone-aware, persisted `restEndsAtEpochMs` / `restFrozenRemainingSec` surviving app kill, `-15s / +15s / Skip` controls).
- Implement live **PR Detector** (`Weight`, `Rep`, `Volume`, `e1RM` with RPE table + Epley fallback, `Form Score`).
- Wire **1-Tap Form Check** on every `WorkoutSet` row → opens `LiveCaptureScreen` or gallery picker → saves `FormAnalysis` (including `velocityLossPct`, `scoreTrendDelta`, `TrainingStyle`, `AnalysisQuality`) linked to that set.

**Exit Criteria:**
- Complete a full 6-exercise workout offline with screen-off rest timers, zero lost data across app kill/restart, and ≥ 1 set analyzed with linked form score.
- Logging a completed set takes ≤ 2 taps from the active workout screen.

---

### Phase 2 — Intelligence, Analytics & Migration (Top-1% Experience)
*Goal: Unlock zero-friction migration from 15+ trackers and differentiate through Form-Gated Progression, fatigue modeling, and biomechanics-aware mid-workout `adapt`.*

**Deliverables:**
- Implement pure history-derived **`ProgressionEngine`** (`OFF`, `LINEAR`, `GREYSKULL`, `DOUBLE`, `TRIPLE`, `STEADY`, `RPE_CEILING`, `WAVE_531` + grid-aware `addStep` + auditable `why`) layered with **`Form-Gated Progression`**.
- Build interactive front/back **Muscle Fatigue & Recovery Map** (`MuscleFatigueEngine`: effective hard sets capped at 12, `0.4×` secondary, RIR floor `0.3`, `ACWR [0.5, 2.0]`, `24h/30h/48h` half-lives, amplified by `velocityLossPct` / `scoreTrendDelta`).
- Add **Scheduled + Reactive Auto-Deload Cycle** (`DeloadEngine`: `60%` sets, `isDeload` / `noProg` flags, 14d e1RM + readiness + form-decay triggers, 3-week cooldown).
- Add **Structural Balance Ratios** (`StructuralBalanceEngine`: stamped `bodyweightKg` + `BodyProfile` lever-arm calibration).
- Build **Progress & Analytics** tab: dual-axis **e1RM + Form Score** charts, weekly muscle volume bands, consistency heatmap, PR history, body weight (7-day rolling trend) & measurements, and shareable summary cards.
- Upgrade AI Coach to **5-Task Allowlist Contract** with **Consent Screen parity**, **`Mid-Workout adapt`** (closed 8-mutation list, never modifies completed sets/routine, stale-check guard, fed by live form/velocity signals), Post-Workout Debrief, Weekly Block Review, and **Offline Copy-for-AI / Paste-Plan bridge**.
- Build **Backup & Portability** module: `.zip` / `.json` backup & restore, CSV export, **`ExerciseFuzzyMatcher`**, and declarative **`MultiFormatCsvImporter` (15+ apps: Hevy, Strong, FitNotes, Lyfta, Fitbod, JEFIT, StrongLifts, Liftosaur, openGym)**.

**Exit Criteria:**
- Importing a real 1-year Hevy/Strong CSV populates full history, PRs, e1RM curves, and muscle map in < 3 seconds.
- Next-session weight/rep targets automatically reflect last session's RIR, linked Form Score, and `noProg` deload flags.
- Mid-workout `adapt` safely skips/rejects stale changes if the user logged another set during inference.

---

### Phase 3 — Biomechanics Expansion, Multi-Provider AI & Sensor-Free VBT
*Goal: Widen the technical moat across more exercises, automate RIR calibration, and open flexible AI provider choice.*

**Deliverables:**
- Expand built-in biomechanical presets in `Exercises.kt` from **10 → 25+ lifts** (e.g., incline bench, flat bench, Bulgarian split squat, Romanian deadlift, hip thrust, cable row, lat pulldown, triceps pushdown, hammer curl, calf raise, goblet squat, front squat, face pull, rear delt fly, upright row).
- Calibrate **`velocityLossPct`** (already emitted in `SetSummary`) into per-lift **Velocity-Loss RIR Assist** to validate user-logged RIR within 1 second after completing a recorded set.
- Add **Live Camera DTW Mode**: run custom `ReferenceTemplate` comparison in real time during `LiveCaptureScreen` (extending beyond gallery clip comparison).
- Upgrade **`LlmCoachClient`** to **Multi-Provider BYOK** (DeepSeek, OpenAI, Anthropic, Gemini, OpenRouter PKCE, LAN Ollama/LM Studio) with static prefix-cache-friendly system prompt, **flat JSON Schema** fallback ladder (`json_schema → json_object → plain`), configurable `max_tokens`, and **1 automated repair round** feeding validation errors verbatim.
- Integrate **Android Health Connect** (sync body weight & write completed strength workouts).
- Wrap long video analysis inside **`WorkManager`** so analyzing 4K/long sets continues reliably even if the user switches apps.

**Exit Criteria:**
- Top 25 gym lifts supported with unit-tested synthetic motion profiles (`TrainerUnitTest`).
- Velocity-loss RIR prompt surfaces within 1 second after completing a recorded set.
- At least 1 local Ollama model and 2 cloud providers pass the flat JSON Schema + repair-round test suite.

---

### Phase 4 — Production Hardening, Monetization & Companion
*Goal: Ship cleanly to Google Play with rock-solid reliability, security, and sustainable AI costs.*

**Deliverables:**
- **API Key Protection & Monetization:** move away from baked-in `BuildConfig.DEEPSEEK_API_KEY` for public builds:
  - *Free Tier:* full offline logger, rest timers, analytics, 100% on-device pose scoring + Body Scan + Custom DTW (zero server cost!).
  - *Pro / AI Tier:* thin authenticated HTTPS backend proxy for DeepSeek/LLM calls (rate-limited, zero client-side secret exposure), plus optional **BYOK (Bring Your Own Key)** power-user mode.
- **Performance & Reliability:**
  - Compose **Baseline Profiles** + macrobenchmarks for < 400 ms cold start and smooth 120 Hz scrolling.
  - Automated Compose UI tests (workout logging flow, rest timer, import/export, route transitions) in GitHub Actions.
  - Release **R8 minification**, **16 KB page-size ELF verification**, and local-only crash/diagnostic log export (in **Profile & Engine Lab**).
  - Signed AAB release pipeline via existing `.github/workflows/android-release.yml`.
- **Optional Wear OS Companion:** tile + watch logging (`weight / reps` via crown) + synced rest timer buzz, mirroring GymMane's standout wearable UX.

---

## 2. Technical Risks & Mitigations

| Risk | Impact | Mitigation |
| :--- | :--- | :--- |
| **Android GPU / OpenCL driver crashes** | Native `SIGSEGV` / `SIGABRT` mid-video | Keep **CPU (XNNPACK)** default, keep MediaPipe `0.10.29+` (16 KB aligned), 2-slot ping-pong buffer, and persistent `SharedPreferences` GPU circuit breaker (`MediaPipePoseBackend.kt`). |
| **OEM Doze killing rest timer** (Samsung/Xiaomi/OnePlus) | Missed rest alerts between sets | Run `RestTimerService` as an explicit `ForegroundService` (`specialUse` / `shortService` compliant with API 36) using `AlarmManager` fallback when needed; link users to battery exemption tip if delayed. |
| **Thermal throttling / battery drain in Live Camera** | FPS drop during long gym sessions | Throttle live inference to `24–30 fps`, keep capture resolution at `480×640`, pause inference between sets when phone is idle/flat, and surface an optional *"Low Power 15 fps"* toggle in Profile & Engine Lab. |
| **Baked LLM API keys extracted from APK** | Unauthorized API spend | Never embed shared API keys in public release APKs. Keep BYOK for dev/power users and route Pro users through a thin authenticated server proxy. |
| **Room schema breaking existing logs** | Data loss on app update | Ship versioned Room `Migration` objects + automated `MigrationTestHelper` tests + export JSON schemas (`exportSchema = true`) checked into git. |
| **Asset licensing issues in Exercise DB** | Play Store takedown / legal risk | Keep JSON seed metadata strictly on **The Unlicense** (`free-exercise-db`). Do not bundle GPL/AGPL code from GymMane/openGym or unverified third-party photos. |
| **LLM number hallucinations** | Erodes user trust / safety | Keep `CoachValidator` mandatory for all 3 AI Coach tiers; reject or flag any metric missing from local JSON and show fallback template reports gracefully. |

---

## 3. Production KPIs & Quality Gates

- **Gym-Floor Speed:** set logging ≤ 2 taps; cold start < 1.0 s (target < 400 ms with Baseline Profiles); 120 Hz scroll jank < 1%.
- **Stability:** ≥ 99.5% crash-free sessions across Android 11–16 arm64 devices (including Samsung S-series, Pixel, OnePlus).
- **On-Device ML Performance:** ≥ 20–30 fps live pose tracking on mid/flagship arm64 CPUs; 0 OOMs on 60s 4K phone videos (single-frame scaled decode + frame cap).
- **Product Value & Retention:**
  - Day-7 / Day-30 workout logging retention
  - % of workouts with ≥ 1 linked Form Check
  - Average **Form Score delta** over 4 weeks on tracked compound lifts
  - AI Coach `CoachValidator` pass rate (target ≥ 95% first-pass verified responses)
