package com.evertrail.gymcoach.profile

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class BodyProfile(
    val heightCm: Double,
    val neckCm: Double,
    val torsoCm: Double,
    val upperArmCm: Double,
    val forearmCm: Double,
    val thighCm: Double,
    val shinCm: Double,
    val shoulderWidthCm: Double,
    val scanMethod: String
) {
    val thighToTorso: Double get() = if (torsoCm > 1.0) thighCm / torsoCm else 0.85
    val shoulderWidthToTorso: Double get() = if (torsoCm > 1.0) shoulderWidthCm / torsoCm else 0.78
    val fullChainCm: Double get() = neckCm + torsoCm + thighCm + shinCm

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
    }

    fun summaryLine(): String = String.format(
        Locale.US,
        "Torso %.0fcm | Arm %.0f+%.0fcm | Leg %.0f+%.0fcm | Shoulders %.0fcm | Femur/Torso %.2f (%s)",
        torsoCm, upperArmCm, forearmCm, thighCm, shinCm, shoulderWidthCm, thighToTorso, scanMethod
    )

    companion object {
        fun fromJson(obj: JSONObject): BodyProfile = BodyProfile(
            heightCm = obj.getDouble("height_cm"),
            neckCm = obj.getDouble("neck_cm"),
            torsoCm = obj.getDouble("torso_cm"),
            upperArmCm = obj.getDouble("upper_arm_cm"),
            forearmCm = obj.getDouble("forearm_cm"),
            thighCm = obj.getDouble("thigh_cm"),
            shinCm = obj.getDouble("shin_cm"),
            shoulderWidthCm = obj.getDouble("shoulder_width_cm"),
            scanMethod = obj.optString("scan_method", "full")
        )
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
