package com.evertrail.gymcoach.core

/**
 * Crash reporting seam (Batch 6). No SDK is bundled and nothing is wired
 * into the app yet — see docs/crash-reporting-decision.md.
 *
 * Design contract for any future implementation:
 * - Opt-in only. [isEnabled] must default to false and become true only
 *   after explicit user consent (onboarding toggle or Settings switch).
 *   Turning it off must stop collection immediately, not next launch.
 * - No personal data in reports: no workout content, body metrics, video,
 *   file paths containing user data, or free-text notes. Stack traces,
 *   app version, device model and OS version only.
 * - Implementations must never throw into callers; reporting is
 *   best-effort and must not mask the original failure.
 */
interface CrashReporter {
    /** Whether the user has opted in to crash reporting. Default: false. */
    val isEnabled: Boolean

    /**
     * Record a non-fatal error. [context] is a short, static, developer-
     * written label (e.g. "pose-model-load") — never user content.
     */
    fun recordNonFatal(throwable: Throwable, context: String)

    /** Breadcrumb-style event label; static strings only, no user data. */
    fun logEvent(name: String)
}

/**
 * Default reporter shipped in V1: collects nothing, sends nothing.
 * Coordinator: provide this instance wherever a [CrashReporter] is needed
 * until a consent-gated SDK implementation is approved (see decision doc).
 */
object NoOpCrashReporter : CrashReporter {
    override val isEnabled: Boolean = false
    override fun recordNonFatal(throwable: Throwable, context: String) = Unit
    override fun logEvent(name: String) = Unit
}

/**
 * Consent state for a future opt-in reporter. Persist [optedIn] in
 * DataStore settings (default false); a real implementation reads it at
 * startup and observes changes so revocation takes effect immediately.
 * Kept as a plain holder so this file has no storage dependency.
 */
class CrashReportingConsent(initialOptedIn: Boolean = false) {
    @Volatile
    var optedIn: Boolean = initialOptedIn
        private set

    fun setOptedIn(value: Boolean) {
        optedIn = value
    }
}
