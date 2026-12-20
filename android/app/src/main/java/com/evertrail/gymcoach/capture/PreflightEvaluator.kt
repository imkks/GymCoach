package com.evertrail.gymcoach.capture

import com.evertrail.gymcoach.pose.PoseFrame
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.trainer.ExercisePreset
import com.evertrail.gymcoach.trainer.KP
import kotlin.math.asin
import kotlin.math.hypot
import kotlin.math.roundToInt

data class JointStatus(
    val index: Int,
    val name: String,
    val required: Boolean,
    val ok: Boolean
)

data class PreflightState(
    val ready: Boolean,
    val prompt: String,
    val yawErrorDeg: Double?,
    val missingRequired: List<String>,
    val jointStatuses: List<JointStatus>,
    val side: String
)

object PreflightEvaluator {
    private const val DEFAULT_FRONT_RATIO = 0.78

    fun evaluate(
        frame: PoseFrame,
        imgW: Int,
        imgH: Int,
        preset: ExercisePreset,
        profile: BodyProfile? = null,
        minConf: Double = 0.35,
        margin: Double = 0.04
    ): PreflightState {
        if (!frame.valid || imgW <= 0 || imgH <= 0) {
            return PreflightState(
                ready = false,
                prompt = "Step into frame so your body is visible",
                yawErrorDeg = null,
                missingRequired = preset.requiredJoints,
                jointStatuses = emptyList(),
                side = "l"
            )
        }

        val lConf = frame.conf[KP.L_SHO] + frame.conf[KP.L_HIP] + frame.conf[KP.L_KNEE] + frame.conf[KP.L_ANK]
        val rConf = frame.conf[KP.R_SHO] + frame.conf[KP.R_HIP] + frame.conf[KP.R_KNEE] + frame.conf[KP.R_ANK]
        val side = if (lConf >= rConf) "l" else "r"

        fun isJointOk(idx: Int): Boolean {
            val px = frame.x[idx]; val py = frame.y[idx]
            return frame.conf[idx] >= minConf &&
                px.isFinite() && py.isFinite() &&
                px >= margin * imgW && px <= (1.0 - margin) * imgW &&
                py >= margin * imgH && py <= (1.0 - margin) * imgH
        }

        val statuses = ArrayList<JointStatus>()
        val missingReq = ArrayList<String>()

        fun checkJointList(names: List<String>, required: Boolean) {
            for (name in names) {
                if (name == "nose") {
                    val ok = isJointOk(KP.NOSE)
                    statuses.add(JointStatus(KP.NOSE, name, required, ok))
                    if (required && !ok) missingReq.add(name)
                } else if (preset.view == "front") {
                    val lIdx = KP.sideJoint("l", name)
                    val rIdx = KP.sideJoint("r", name)
                    val lOk = isJointOk(lIdx)
                    val rOk = isJointOk(rIdx)
                    statuses.add(JointStatus(lIdx, "l_$name", required, lOk))
                    statuses.add(JointStatus(rIdx, "r_$name", required, rOk))
                    if (required && (!lOk || !rOk)) missingReq.add(name)
                } else {
                    val idx = KP.sideJoint(side, name)
                    val ok = isJointOk(idx)
                    statuses.add(JointStatus(idx, name, required, ok))
                    if (required && !ok) missingReq.add(name)
                }
            }
        }

        checkJointList(preset.requiredJoints, required = true)
        checkJointList(preset.optionalJoints, required = false)

        // Single-frame camera yaw estimate
        var yawErr: Double? = null
        val shoHipOk = listOf(KP.L_SHO, KP.R_SHO, KP.L_HIP, KP.R_HIP).all {
            frame.conf[it] >= minConf && frame.x[it].isFinite() && frame.y[it].isFinite()
        }
        if (shoHipOk) {
            val midShoX = 0.5 * (frame.x[KP.L_SHO] + frame.x[KP.R_SHO])
            val midShoY = 0.5 * (frame.y[KP.L_SHO] + frame.y[KP.R_SHO])
            val midHipX = 0.5 * (frame.x[KP.L_HIP] + frame.x[KP.R_HIP])
            val midHipY = 0.5 * (frame.y[KP.L_HIP] + frame.y[KP.R_HIP])
            val torso = hypot(midShoX - midHipX, midShoY - midHipY)
            val shoW = hypot(frame.x[KP.L_SHO] - frame.x[KP.R_SHO], frame.y[KP.L_SHO] - frame.y[KP.R_SHO])
            if (torso > 5.0) {
                val refFrontRatio = profile?.shoulderWidthToTorso?.takeIf { it.isFinite() && it > 0.2 } ?: DEFAULT_FRONT_RATIO
                val angleFromSide = Math.toDegrees(asin(((shoW / torso) / refFrontRatio).coerceIn(0.0, 1.0)))
                yawErr = if (preset.view == "side") angleFromSide else 90.0 - angleFromSide
            }
        }

        val (ready, prompt) = when {
            missingReq.isNotEmpty() -> {
                val stepBack = missingReq.any { it == "ank" || it == "knee" || it == "nose" }
                val msg = if (stepBack) {
                    "Step back — ${missingReq.joinToString(", ")} not visible"
                } else {
                    "Adjust position — ${missingReq.joinToString(", ")} hidden"
                }
                false to msg
            }
            yawErr != null && yawErr > 25.0 -> {
                val msg = if (preset.view == "side") {
                    "Turn more sideways (~${yawErr.roundToInt()}° off)"
                } else {
                    "Face the camera (~${yawErr.roundToInt()}° off)"
                }
                false to msg
            }
            else -> true to "Position locked ✓ Hold steady..."
        }

        return PreflightState(
            ready = ready,
            prompt = prompt,
            yawErrorDeg = yawErr,
            missingRequired = missingReq,
            jointStatuses = statuses,
            side = side
        )
    }
}
