# Crash reporting decision

Status: **decided for V1 — no SDK, opt-in design ready.**
Code seam: `core/CrashReporter.kt` (interface + `NoOpCrashReporter`).

## Context

GymCoach is offline-first, no-account, and markets "video never leaves the
phone; no tracking." Any crash SDK is a third-party data flow that must be
declared in Play's data-safety form and the privacy policy, and it cuts
against the trust positioning unless consent is explicit. At the same
time, pose inference (MediaPipe/ONNX native code, GPU delegates) is
exactly the kind of stack that crashes on specific OEM devices — flying
blind in closed testing would hurt.

## Options

| Option | Pros | Cons |
|---|---|---|
| **None (V1)** | Zero data flow; data-safety form stays "no collection"; no SDK weight or Play policy surface | No visibility into field crashes; rely on Play Console Android vitals (aggregated, no setup) + tester reports |
| **Sentry** | Open-source SDK, self-hostable later, good native (NDK) crash support, generous free tier, fine-grained PII scrubbing | New account + DSN in app; data-safety declaration; must verify no default PII (IP, device ids) collection |
| **Firebase Crashlytics** | Best-in-class Android integration, free, ties into Play vitals | Pulls in Firebase/Google services identity; heaviest trust/privacy optics for a "no tracking" app; data flows to Google |

## Recommendation

1. **V1 / closed testing: ship `NoOpCrashReporter`.** Use Play Console
   Android vitals + closed-test feedback for crash visibility. This keeps
   the privacy story airtight for launch.
2. **If field crashes prove undiagnosable** (e.g. native pose crashes on
   devices we can't reproduce), adopt **Sentry** behind the existing
   interface — it is the only option that can later be self-hosted and
   scrubbed to stack-trace-only.
3. **Not Crashlytics**, unless the product later adopts Firebase for other
   reasons; don't import an identity platform for crash logs alone.

## Opt-in consent design (required before any SDK ships)

- **Default off.** No collection before consent; the SDK must not even
  initialize (some SDKs phone home on init) until the user opts in.
- **Ask once, plainly**, during onboarding or first Settings visit:
  "Share anonymous crash reports? Stack traces and device model only —
  never workouts, body data, or video." [Share] [No thanks]. No dark
  patterns; declining changes nothing else in the app.
- **Revocable** in Settings at any time; revocation stops collection
  immediately (observe `CrashReportingConsent` changes), not next launch.
- **Data minimization:** disable IP/device-id collection, breadcrumbs
  limited to static event labels via `CrashReporter.logEvent`, no user
  content in `recordNonFatal` context strings, scrub file paths.
- **Disclosure updates in the same release:** privacy policy section,
  Play data-safety ("Crash logs", opt-in, not shared), and this doc.
- **R8:** upload `mapping.txt` for the exact release build so obfuscated
  traces deobfuscate; proguard rules already keep `SourceFile`/
  `LineNumberTable`.

## Coordinator wiring notes

- Provide `NoOpCrashReporter` wherever a `CrashReporter` is injected;
  no `MainActivity` changes needed for V1.
- Persist consent in DataStore settings (default `false`) when the
  Settings toggle is built; `CrashReportingConsent` is the in-memory
  holder a future implementation observes.
