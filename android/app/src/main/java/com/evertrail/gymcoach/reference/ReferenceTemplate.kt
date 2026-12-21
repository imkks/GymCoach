package com.evertrail.gymcoach.reference

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class ReferenceTemplate(
    val id: String,
    val name: String,
    val cameraView: String,          // "side" or "front"
    val primaryJoint: String,        // auto-picked from wri, sho, hip, knee
    val start: String,               // "bottom" or "top"
    val minRangeCm: Double,
    val minGapS: Double,
    val avgLiftS: Double,
    val avgLowerS: Double,
    val featureNames: List<String>,
    val featureWeights: DoubleArray,
    val canonicalCurve: Array<DoubleArray>, // [50][5]
    val requiredJoints: List<String>,
    val toleranceDeg: Double = 14.0,
    val refRepCount: Int = 0,
    val turningPointIdx: Int = 25
) {
    fun topWeightedSummary(): String {
        val pairs = featureNames.indices
            .map { i -> featureNames[i].removeSuffix("_deg") to featureWeights[i] }
            .filter { it.second > 0.05 }
            .sortedByDescending { it.second }
            .take(3)
        return pairs.joinToString(", ") { String.format(Locale.US, "%s %.0f%%", it.first, it.second * 100.0) }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("camera_view", cameraView)
        put("primary_joint", primaryJoint)
        put("start", start)
        put("min_range_cm", minRangeCm)
        put("min_gap_s", minGapS)
        put("avg_lift_s", avgLiftS)
        put("avg_lower_s", avgLowerS)
        put("tolerance_deg", toleranceDeg)
        put("ref_rep_count", refRepCount)
        put("turning_point_idx", turningPointIdx)
        put("feature_names", JSONArray().apply { featureNames.forEach { put(it) } })
        put("feature_weights", JSONArray().apply { featureWeights.forEach { put(it) } })
        put("required_joints", JSONArray().apply { requiredJoints.forEach { put(it) } })
        put("canonical_curve", JSONArray().apply {
            canonicalCurve.forEach { row ->
                put(JSONArray().apply {
                    row.forEach { v -> put(if (v.isFinite()) v else JSONObject.NULL) }
                })
            }
        })
    }

    companion object {
        fun fromJson(obj: JSONObject): ReferenceTemplate {
            val fNamesArr = obj.getJSONArray("feature_names")
            val fNames = List(fNamesArr.length()) { fNamesArr.getString(it) }

            val fWeightsArr = obj.getJSONArray("feature_weights")
            val fWeights = DoubleArray(fWeightsArr.length()) { fWeightsArr.getDouble(it) }

            val reqArr = obj.getJSONArray("required_joints")
            val reqJoints = List(reqArr.length()) { reqArr.getString(it) }

            val curveArr = obj.getJSONArray("canonical_curve")
            val curve = Array(curveArr.length()) { i ->
                val row = curveArr.getJSONArray(i)
                DoubleArray(row.length()) { j -> if (row.isNull(j)) Double.NaN else row.getDouble(j) }
            }
            return ReferenceTemplate(
                id = obj.getString("id"),
                name = obj.getString("name"),
                cameraView = obj.getString("camera_view"),
                primaryJoint = obj.getString("primary_joint"),
                start = obj.getString("start"),
                minRangeCm = obj.getDouble("min_range_cm"),
                minGapS = obj.getDouble("min_gap_s"),
                avgLiftS = obj.getDouble("avg_lift_s"),
                avgLowerS = obj.getDouble("avg_lower_s"),
                featureNames = fNames,
                featureWeights = fWeights,
                canonicalCurve = curve,
                requiredJoints = reqJoints,
                toleranceDeg = obj.optDouble("tolerance_deg", 14.0),
                refRepCount = obj.optInt("ref_rep_count", 0),
                turningPointIdx = obj.optInt("turning_point_idx", 25)
            )
        }
    }
}

object ReferenceTemplateStore {
    private fun dir(context: Context): File = File(context.filesDir, "templates").apply { mkdirs() }

    fun listAll(context: Context): List<ReferenceTemplate> =
        dir(context).listFiles { f -> f.extension == "json" }
            ?.sortedBy { it.name }
            ?.mapNotNull { f ->
                try {
                    ReferenceTemplate.fromJson(JSONObject(f.readText()))
                } catch (_: Exception) {
                    null
                }
            } ?: emptyList()

    fun load(context: Context, id: String): ReferenceTemplate? {
        val f = File(dir(context), "$id.json")
        if (!f.exists()) return null
        return try {
            ReferenceTemplate.fromJson(JSONObject(f.readText()))
        } catch (_: Exception) {
            null
        }
    }

    fun save(context: Context, template: ReferenceTemplate) {
        File(dir(context), "${template.id}.json").writeText(template.toJson().toString(2))
    }

    fun delete(context: Context, id: String) {
        val f = File(dir(context), "$id.json")
        if (f.exists()) f.delete()
    }
}
