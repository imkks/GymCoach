package com.evertrail.gymcoach.profile

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** Segment keys used in [BodyProfile.measuredSegments] / [BodyProfile.segmentCv]. */
object BodySegment {
    const val NECK = "neck"
    const val TORSO = "torso"
    const val UPPER_ARM = "upper_arm"
    const val FOREARM = "forearm"
    const val THIGH = "thigh"
    const val SHIN = "shin"
    const val SHOULDER_WIDTH = "shoulder_width"

    val ALL: List<String> = listOf(NECK, TORSO, UPPER_ARM, FOREARM, THIGH, SHIN, SHOULDER_WIDTH)

    fun label(key: String): String = when (key) {
        NECK -> "Neck"
        TORSO -> "Torso"
        UPPER_ARM -> "Upper arm"
        FOREARM -> "Forearm"
        THIGH -> "Thigh"
        SHIN -> "Shin"
        SHOULDER_WIDTH -> "Shoulder width"
        else -> key
    }
}

/**
 * Body proportions from a scan.
 *
 * Proportions (segment ratios) are estimated from the scan itself. Absolute cm
 * values are those ratios scaled by the user-entered [heightCm] — a single
 * camera cannot measure absolute height without a reference object, so the
 * entered height is the scale anchor and is never presented as measured.
 *
 * [measuredSegments] records which segments were actually measured in the
 * scan. Segments not in the set fell back to population-average proportions
 * and must be treated as lower trust downstream. `null` means a legacy
 * profile saved before this tracking existed; those are trusted as before
 * (no behaviour regression for existing users).
 */
data class BodyProfile(
    val heightCm: Double,
    val neckCm: Double,
    val torsoCm: Double,
    val upperArmCm: Double,
    val forearmCm: Double,
    val thighCm: Double,
    val shinCm: Double,
    val shoulderWidthCm: Double,
    val scanMethod: String,
    /** Segments measured from the scan; null = legacy profile (unknown, trusted). */
    val measuredSegments: Set<String>? = null,
    /** Per-segment robust spread (IQR / median) of the gated frame values. */
    val segmentCv: Map<String, Double> = emptyMap(),
    /** Frames that contributed to the core (chain/torso) measurement; 0 = legacy/unknown. */
    val validFrameCount: Int = 0,
    /** 0-100 scan quality; NaN = legacy/unknown. */
    val qualityScore: Double = Double.NaN,
    /** Honest caveats for the user, e.g. assumed segments or height cross-check. */
    val warnings: List<String> = emptyList()
) {
    val thighToTorso: Double get() = if (torsoCm > 1.0) thighCm / torsoCm else 0.85
    val shoulderWidthToTorso: Double get() = if (torsoCm > 1.0) shoulderWidthCm / torsoCm else 0.78
    val fullChainCm: Double get() = neckCm + torsoCm + thighCm + shinCm

    /** True if [segment] was measured in the scan (legacy profiles count as measured). */
    fun isMeasured(segment: String): Boolean = measuredSegments?.contains(segment) ?: true

    fun isAssumed(segment: String): Boolean = measuredSegments != null && segment !in measuredSegments

    /** Segments that fell back to population averages; empty for legacy profiles. */
    val assumedSegments: List<String>
        get() = measuredSegments?.let { m -> BodySegment.ALL.filter { it !in m } } ?: emptyList()

    val measuredCount: Int get() = measuredSegments?.size ?: BodySegment.ALL.size

    val qualityLabel: String
        get() = when {
            !qualityScore.isFinite() -> "Unknown"
            qualityScore >= 80.0 -> "High"
            qualityScore >= 55.0 -> "Medium"
            else -> "Low"
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("height_cm", heightCm)
        put("neck_cm", neckCm)
        put("torso_cm", torsoCm)
        put("upper_arm_cm", upperArmCm)
        put("forearm_cm", forearmCm)
        put("thigh_cm", thighCm)
        put("shin_cm", shinCm)
        put("shoulder_width_cm", shoulderWidthCm)
        put("scan_method", scanMethod)
        put("thigh_to_torso", thighToTorso)
        put("shoulder_width_to_torso", shoulderWidthToTorso)
        measuredSegments?.let { put("measured_segments", JSONArray(it.sorted())) }
        if (segmentCv.isNotEmpty()) {
            put("segment_cv", JSONObject().apply {
                segmentCv.forEach { (k, v) -> if (v.isFinite()) put(k, v) }
            })
        }
        if (validFrameCount > 0) put("valid_frame_count", validFrameCount)
        if (qualityScore.isFinite()) put("quality_score", qualityScore)
        if (warnings.isNotEmpty()) put("warnings", JSONArray(warnings))
    }

    fun summaryLine(): String {
        val base = String.format(
            Locale.US,
            "Torso %.0fcm | Arm %.0f+%.0fcm | Leg %.0f+%.0fcm | Shoulders %.0fcm | Femur/Torso %.2f (%s)",
            torsoCm, upperArmCm, forearmCm, thighCm, shinCm, shoulderWidthCm, thighToTorso, scanMethod
        )
        val assumed = assumedSegments
        return if (assumed.isEmpty()) base
        else base + " | estimated from average: " + assumed.joinToString(", ") { BodySegment.label(it) }
    }

    companion object {
        fun fromJson(obj: JSONObject): BodyProfile {
            val measured = if (obj.has("measured_segments")) {
                val arr = obj.optJSONArray("measured_segments")
                if (arr == null) null else buildSet<String> {
                    for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            } else null
            val cv = obj.optJSONObject("segment_cv")?.let { cvObj ->
                buildMap<String, Double> {
                    cvObj.keys().forEach { k ->
                        val v = cvObj.optDouble(k, Double.NaN)
                        if (v.isFinite()) put(k, v)
                    }
                }
            } ?: emptyMap()
            val warnings = obj.optJSONArray("warnings")?.let { arr ->
                buildList<String> {
                    for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            } ?: emptyList()
            return BodyProfile(
                heightCm = obj.getDouble("height_cm"),
                neckCm = obj.getDouble("neck_cm"),
                torsoCm = obj.getDouble("torso_cm"),
                upperArmCm = obj.getDouble("upper_arm_cm"),
                forearmCm = obj.getDouble("forearm_cm"),
                thighCm = obj.getDouble("thigh_cm"),
                shinCm = obj.getDouble("shin_cm"),
                shoulderWidthCm = obj.getDouble("shoulder_width_cm"),
                scanMethod = obj.optString("scan_method", "full"),
                measuredSegments = measured,
                segmentCv = cv,
                validFrameCount = obj.optInt("valid_frame_count", 0),
                qualityScore = obj.optDouble("quality_score", Double.NaN),
                warnings = warnings
            )
        }
    }
}

object BodyProfileStore {
    private const val FILE_NAME = "body_profile.json"

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun load(context: Context): BodyProfile? {
        val f = file(context)
        if (!f.exists()) return null
        return try {
            BodyProfile.fromJson(JSONObject(f.readText()))
        } catch (_: Exception) {
            null
        }
    }

    fun save(context: Context, profile: BodyProfile) {
        file(context).writeText(profile.toJson().toString(2))
    }

    fun clear(context: Context) {
        val f = file(context)
        if (f.exists()) f.delete()
    }
}
