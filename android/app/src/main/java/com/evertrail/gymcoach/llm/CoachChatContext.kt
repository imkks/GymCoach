package com.evertrail.gymcoach.llm

/**
 * Factual context for the coach chatbot, built ONLY from real on-device
 * repository data (logged workout count, persisted form analyses,
 * onboarding picks). No video, no raw measurements, no identifiers.
 * Returns null when there is nothing real to say — the chat then sends
 * no context message at all rather than inventing one.
 */
data class CoachChatFacts(
    val loggedWorkoutCount: Int = 0,
    val formCheckCount: Int = 0,
    /** Display label of the most recent form-checked exercise. */
    val lastFormExerciseLabel: String? = null,
    val lastFormScore: Int? = null,
    /** Deterministic fix-first cue from the most recent form check. */
    val lastFormFixFirst: String? = null,
    val goalLabel: String? = null,
    val experienceLabel: String? = null,
    val equipmentLabel: String? = null,
    val unitsLabel: String? = null
)

/**
 * The labelled data message prepended (role=user) to the first turn of
 * a chat session. The persona is server-side; this is data, not a
 * system prompt, and it says so.
 */
fun buildCoachContextMessage(facts: CoachChatFacts): String? {
    val lines = ArrayList<String>()
    if (facts.loggedWorkoutCount > 0) {
        lines.add("- Logged workouts in the app: ${facts.loggedWorkoutCount}")
    }
    if (facts.formCheckCount > 0) {
        lines.add("- Form checks analyzed on-device: ${facts.formCheckCount}")
    }
    val last = facts.lastFormExerciseLabel
    if (last != null && facts.lastFormScore != null) {
        lines.add("- Most recent form check: $last, score ${facts.lastFormScore}/100")
    } else if (last != null) {
        lines.add("- Most recent form check: $last (no score)")
    }
    facts.lastFormFixFirst?.takeIf { it.isNotBlank() }?.let {
        lines.add("- Fix-first cue from that check: $it")
    }
    facts.goalLabel?.let { lines.add("- Training goal: $it") }
    facts.experienceLabel?.let { lines.add("- Experience: $it") }
    facts.equipmentLabel?.let { lines.add("- Equipment: $it") }
    facts.unitsLabel?.let { lines.add("- Preferred units: $it") }
    if (lines.isEmpty()) return null
    return buildString {
        append("[Data from the user's GymCoach app, measured/logged on-device. ")
        append("Use only these numbers about the user; do not invent others.]\n")
        append(lines.joinToString("\n"))
    }
}

/**
 * Deterministic offline summary shown when the backend is unreachable
 * or unconfigured. This is the app's own measured data, clearly
 * labelled as such — never presented as an LLM reply.
 */
fun buildOfflineCoachSummary(facts: CoachChatFacts): String {
    val last = facts.lastFormExerciseLabel
    if (last == null) {
        return "No form checks yet. Run a form check and your score plus " +
            "one fix to work on will show up here, online or offline."
    }
    return buildString {
        append("Last form check: $last")
        if (facts.lastFormScore != null) append(", score ${facts.lastFormScore}/100")
        append(".")
        val fix = facts.lastFormFixFirst?.takeIf { it.isNotBlank() }
        if (fix != null) {
            append(" Fix first: $fix")
        } else if (facts.lastFormScore != null) {
            append(" No single fault stood out on that set.")
        }
        if (facts.formCheckCount > 1) {
            append(" (${facts.formCheckCount} form checks analyzed so far.)")
        }
    }
}
