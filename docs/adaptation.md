# Adaptation, deload & reminders (Batch 7)

Deterministic next-session prescriptions — no LLM, no cloud. The same
logged history always produces the same target, and every target carries a
plain-language rationale with the numbers behind it.

## Where things live

| Piece | File |
|---|---|
| Pure rules engine | `android/.../domain/AdaptationEngine.kt` |
| Targets for the suggested routine | `android/.../feature/adaptation/AdaptationViewModel.kt` |
| Targets UI | `android/.../ui/components/NextTargetsCard.kt`, rendered in `TodayScreen` |
| Reminder scheduling + notification | `android/.../feature/reminders/WorkoutReminders.kt` |
| Pure next-trigger math (+ tests) | `android/.../feature/reminders/ReminderSchedule.kt` |
| Reminder settings UI | `android/.../ui/components/ReminderSettingsCard.kt` |
| Persisted state | `AppSettings` in `data/SettingsRepository.kt` (DataStore) |

## How a target is produced

For each exercise in the *suggested* routine (the same
least-recently-used suggestion Today already shows), the ViewModel builds:

- **History** — completed non-warmup sets (`working` / `drop` / `failure`)
  from *finished* workouts only, grouped into sessions, most recent 12.
  Warmups and in-progress workouts never drive adaptation.
- **Form signal** — latest form-check score for the exercise plus the most
  frequent recurring fault across the last 10 checks (matched by exercise
  id, falling back to trainer preset key for pre-link analyses).
- **Readiness** — a 0–100 score forwarded by the coordinator
  (`AdaptationViewModel.setReadinessScore`); unknown readiness never
  blocks progression.
- **Prescription frame** — the routine's target sets and rep range
  (defaulting to 8–12 when the routine leaves them unset) and the
  exercise's load increment from the catalog.

Time- and distance-logged exercises are omitted from targets: there is no
rep/load prescription to adapt. Bodyweight work progresses reps only.

## Rules overview

`AdaptationEngine.nextTarget` evaluates rules top-down; the first that
fires wins. The engine KDoc is the source of truth for thresholds; in
short:

0. **No usable history** → `HOLD` with no prescribed load: start
   conservative and establish a baseline. (The targets card's empty state
   is equally honest: "Log a workout to unlock targets".)
1. **Deload active** → `DELOAD`: −10% load, sets cut to ~60%. Beats
   everything, including form and readiness.
2. **Stall** — 3 most recent sessions with no e1RM/volume progress over the
   prior best → `DELOAD`, or `VARIATION` (swap to a close variation ~10%
   lighter) when a recurring form fault accompanies the stall. Topping the
   rep range on every set breaks the stall via rule 6 instead.
3. **Form gate** — latest form score < 70 or a fault recurring ≥ 2 times →
   `HOLD`. Never add load onto breaking form.
4. **Readiness** — < 40 → `REDUCE_LOAD` ~7.5% and drop a set; 40–59 →
   `HOLD`.
5. **RPE** — top sets averaging ≥ 9.5 → `HOLD` (or `REDUCE_LOAD` if reps
   also fell below the range); ≤ 7 with all sets in range → `ADD_LOAD`
   one increment immediately.
6. **Double progression** — every set at/above the range top → `ADD_LOAD`
   one increment, reps reset to the range bottom; all sets in range →
   `ADD_REP`; below the floor → `HOLD`, or `REDUCE_LOAD` when far below
   or grinding.

`AdaptationEngine.volumeAdjustment` additionally maps weekly sets per
muscle + readiness + experience to a ±sets delta against volume landmarks
(MEV/MRV); wiring it into routine editing is future work.

## Deload week

- Started from Today when a target's action is `DELOAD` ("Start deload
  week"), ended early from the deload banner, and auto-expires after
  7 days. State is persisted (`deloadActive` + `deloadUntilMillis` in
  DataStore), so it survives restart; an expired end time reads as
  inactive even if the flag was never flipped back.
- While active, every target is recomputed as a deload prescription
  (rule 1), so the card and any routine auto-fill stay consistent.
- `VARIATION` targets deliberately do **not** offer "Start deload week" —
  their rationale already prescribes swapping the exercise.

## Workout reminders

- Opt-in only. `POST_NOTIFICATIONS` is requested at runtime solely when
  the user turns reminders on (Android 13+); denying it leaves reminders
  off. No exact-alarm permission: delivery is WorkManager-approximate and
  the settings UI says so.
- Scheduling is a single unique one-time WorkManager job for the next
  selected day/time (`ReminderSchedule.nextTriggerMillis`, strictly-after
  semantics so a firing worker can never reschedule itself). The worker
  re-reads stored settings before notifying — a disable that raced the
  enqueue produces no notification — then schedules the next occurrence.
  WorkManager persists across reboot; no boot receiver needed.
- Days are ISO day-of-week (Mon = 1 … Sun = 7), default pre-selection
  Mon/Wed/Fri at 17:30, but nothing fires until enabled. Disabling cancels
  the unique work. If notification permission is revoked after enabling,
  scheduled work is kept and delivery silently resumes on re-grant; the
  settings card warns while blocked.
- Tapping the notification opens the app (launch intent). A branded
  monochrome notification icon drawable is still TODO — a system alarm
  icon is used meanwhile.

## Deferred

- **Home-screen widget** (next workout / targets at a glance): deferred.
  Needs a Glance/AppWidget surface, its own update cadence tied to
  workout completion, and design work; the in-app Today card is the
  Batch 7 surface.
- **Health Connect** (sleep/HRV/steps feeding readiness): deferred. It
  needs the Health Connect permission/consent flow, per-data-type
  rationale strings, and on-device testing of grant/revoke behaviour
  across Android versions before any readiness number can honestly claim
  to use it. Until then readiness is self-reported only.
- **Volume-landmark auto-adjustment** of routines
  (`volumeAdjustment` exists in the engine; no UI yet).
- **Routine auto-fill from targets**: `AdaptationViewModel
  .targetsByExerciseId` is exposed for prefilling set weight/reps when a
  workout starts from the routine; coordinator integration pending.
