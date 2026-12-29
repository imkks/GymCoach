# GymCoach Privacy Policy

_Last updated: [TODO date] · Effective: [TODO date]_

> Draft for review before publication. Host this at a public URL and link
> it from the Play Store listing and in-app Settings before release.

GymCoach is a form-first training log. It is built to work without an
account and to keep your training data on your phone.

## What stays on your device

- **Camera and video.** Form checks use your camera or a video you pick.
  Pose estimation runs entirely on-device. Video frames are processed in
  memory and are not uploaded, and GymCoach does not record or store video
  unless you explicitly save or share it yourself.
- **Training data.** Workouts, routines, sets, body metrics, form-analysis
  results (scores and joint-angle numbers, not video), settings and any
  custom exercises are stored in a local database on your device.
- **No account.** V1 has no sign-up, no login, and no cloud sync. We do
  not operate a server that receives your training data.

## What leaves your device, and only when you ask

- **Export / share.** If you export your data (JSON/CSV) or share a file,
  it goes wherever you send it, using Android's share sheet or file
  picker. That transfer is initiated by you; we never see the file.
- **Coaching data.** If you choose **Save coaching data**, the JSON file
  includes your notes, the exercise report, timing, joint positions,
  tracking confidence and available back outline measurements. The file
  excludes images, video and the original file location. Movement data can
  be personal. Choose a private destination and review notes before sharing.
  A cloud storage provider you select may sync the file to your account.
- **Model downloads.** The app may download pose-model files over HTTPS.
  These requests fetch static files and contain no personal data.
- **Crash reports (opt-in, future).** Crash reporting is off by default.
  If a future version offers it and you opt in, reports contain stack
  traces, app version, device model and OS version only — never workout
  content, body metrics, or video. See `crash-reporting-decision.md`.

## What we do not do

- No ads. No advertising identifiers.
- No third-party analytics or tracking SDKs.
- No sale or sharing of personal data (we don't collect any to sell).

## Permissions

- **Camera** — live form checks. Optional; the logging features work
  without it.
- **Internet** — pose-model downloads (and, in a future version, the
  optional AI coach described below).
- **Vibrate** — rest-timer alerts.

## Future AI coach (not in V1)

A later version may offer an optional AI coach. If it ships, it will be
off unless you enable it, and only derived numbers (e.g. set summaries and
form scores) — never video — will be sent to a backend service that
forwards them to a language-model provider. This policy will be updated,
with the provider named, before that feature is released. No LLM API key
is embedded in the released app.

## Health disclaimer

GymCoach is a training tool, not medical advice. Form scores are estimates
from camera pose tracking and can be wrong. It does not diagnose, treat,
or prevent any injury or condition. If you feel pain, stop and consider
seeing a qualified professional.

## Your choices

- Delete everything by clearing app storage or uninstalling; because data
  is local-only, that fully removes it.
- Export a copy any time from Settings before deleting.
- Revoke camera permission any time in Android Settings.

## Children

GymCoach is not directed at children under 13 (or the minimum age in your
region).

## Changes

Material changes will be noted here with a new "last updated" date, and
in-app before they take effect where they affect data leaving the device.

## Contact

[TODO email — a monitored address is required for the Play listing]
