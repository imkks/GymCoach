# Play Store listing draft

> Draft copy. Verify every claim against the shipped build before
> submitting; Play rejects health claims that overstate capability.

## Title (30 chars max)

`GymCoach: Form Check & Log` (26)

## Short description (80 chars max)

`Log every set. Check your form with the camera — on-device, no account.` (72)

## Full description

GymCoach is a form-first AI coach that is also your training log. Logging
apps never see your form; form-check apps forget your training. GymCoach
closes the loop: plan a workout, log each set, check it with the camera,
and let every form fault feed your next session.

**Form check, honestly tiered**
- Live guided capture and video upload with per-rep 0–100 scores and one
  clear top fix per rep.
- 10 exercises get full checklist scoring (squat, deadlift/RDL, push-up,
  overhead press, row, pull-up, lunge, curl, lateral raise, front/side
  squat views). More get rep counting plus basic depth/tempo/symmetry
  checks. Machine and cable work is log-only — the camera can't judge it
  honestly, so we don't pretend it can.
- Pose estimation runs entirely on your phone. Video never leaves the
  device.

**A log that's faster than a notebook**
- Routines, starter templates, sets/reps/weight, RPE, set types, rest
  timer, automatic PR detection, full history with edit and duplicate.
- 60-exercise catalog with search, filters, favorites and custom
  exercises.

**Progress you can see**
- e1RM, volume and weekly sets per muscle group, form-score trends,
  streaks, bodyweight and measurement tracking.
- Offline calculators: 1RM, %1RM and rep-max tables, warm-up sets, BMI,
  TDEE and macros.

**Your data stays yours**
- No account, no ads, no tracking. Everything is stored on-device.
- Export and import your full history (JSON/CSV) any time.

GymCoach is a training tool, not medical advice. Form scores are camera
estimates and can be wrong; if something hurts, stop and consider a
qualified professional.

## Feature bullets (for screenshots / promo)

- Per-rep form scores with one top fix
- On-device pose — video never leaves your phone
- 60 exercises, honest form tiers
- Routines, rest timer, PRs, history
- e1RM / volume / form trends
- No account. No ads. Export anytime.

## Screenshot shot-list (phone, 1080×1920 or device-native)

1. Today tab — streak, today's workout, volt-on-obsidian hero.
2. Live form check mid-squat — skeleton overlay + rep score visible.
3. Set analysis report — score, top fix, repeated-mistake callout.
4. Active workout — sets grid, rest timer running.
5. Exercise library — search + tier badges (A/B/C) visible.
6. Progress — e1RM chart + weekly muscle sets.
7. Calculators — 1RM table.
8. Settings/privacy — export + "video stays on-device" note.

Capture on a real device with realistic (seeded demo) data; no mock
numbers that the app can't produce. Feature graphic (1024×500): obsidian
field, volt dumbbell mark, title + short description line.

## Data safety form — draft answers

Verify against the final build's actual behavior before submitting.

- **Does your app collect or share any of the required user data types?**
  No (V1: no account, no analytics, no crash SDK; data is on-device only).
  - Camera/video: processed on-device, not collected, not shared.
  - Health & fitness data (workouts, body metrics): stored on-device
    only; user-initiated export is not "sharing" by the developer.
  - If opt-in crash reporting ships later: declare "Crash logs" +
    "Diagnostics", collected only with opt-in, not shared, encrypted in
    transit, deletable on request.
- **Is all user data encrypted in transit?** N/A for V1 (no transmission);
  model downloads are HTTPS.
- **Can users request data deletion?** Data is local; uninstall/clear
  storage deletes it. Provide the contact email for questions.
- **Privacy policy URL:** [TODO — host docs/privacy-policy.md publicly]
- **Ads:** No ads. **Target audience:** 18+ / not directed at children.
- **Health apps declaration:** fitness tracking; include the not-medical-
  advice disclaimer in the listing (above).

## Release notes template (first release)

`First release: training log + on-device form checks for 10 exercises,
60-exercise catalog, progress charts, calculators, export/import.`
