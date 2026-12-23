package com.evertrail.gymcoach.feature.onboarding

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.BodyMetricRepository
import com.evertrail.gymcoach.data.BodyMetricType
import com.evertrail.gymcoach.data.EquipmentAccess
import com.evertrail.gymcoach.data.ExperienceLevel
import com.evertrail.gymcoach.data.GymCoachDatabase
import com.evertrail.gymcoach.data.SettingsRepository
import com.evertrail.gymcoach.data.TrainingGoal
import com.evertrail.gymcoach.data.UnitSystem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.first,
    val draft: OnboardingDraft = OnboardingDraft(),
    /** True while the finish/skip write is in flight (buttons disabled). */
    val isSaving: Boolean = false,
    /** Set once persistence succeeded; the screen then calls its callback. */
    val completedResult: OnboardingResult? = null,
    val completedViaSkip: Boolean = false
) {
    val canContinue: Boolean get() = OnboardingLogic.canContinue(step, draft)
    val isLastStep: Boolean get() = step.isLast
}

/**
 * Onboarding flow state + persistence (Batch 6).
 *
 * Owns the step machine and draft; on finish/skip it writes through
 * [SettingsRepository.completeOnboarding] (which also flips
 * `onboardingCompleted`) and, when a bodyweight was entered, records it
 * as a [BodyMetricType.WEIGHT] entry so Progress/Body screens see it.
 * Skip persists whatever partial answers exist, so bailing out halfway
 * never loses the picks already made. Camera permission is NOT requested
 * here — the priming step only explains; MainActivity owns the request.
 */
class OnboardingViewModel(
    private val settingsRepository: SettingsRepository,
    private val bodyMetricRepository: BodyMetricRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    fun selectGoal(goal: TrainingGoal) = updateDraft { it.copy(goal = goal) }

    fun selectExperience(experience: ExperienceLevel) =
        updateDraft { it.copy(experience = experience) }

    fun selectEquipment(equipment: EquipmentAccess) =
        updateDraft { it.copy(equipment = equipment) }

    /** Units toggle on the body step; converts entered values, see Logic. */
    fun selectUnits(units: UnitSystem) =
        updateDraft { OnboardingLogic.withUnits(it, units) }

    fun setBodyweightText(text: String) =
        updateDraft { it.copy(bodyweightText = text) }

    fun setHeightText(text: String) = updateDraft { it.copy(heightText = text) }

    /** Null = "decide later". */
    fun selectRoutine(routineId: String?) =
        updateDraft { it.copy(routineId = routineId) }

    /** Continue button: advance, or finish when on the last step. */
    fun continueFlow() {
        val current = _state.value
        if (current.isSaving || current.completedResult != null) return
        if (!current.canContinue) return
        if (OnboardingLogic.isFinishStep(current.step, current.draft)) {
            finish(viaSkip = false)
        } else {
            val next = OnboardingLogic.advance(current.step, current.draft)
            if (next != null) _state.update { it.copy(step = next) }
        }
    }

    /** Back button; returns false on the first step (nothing to go back to). */
    fun goBack(): Boolean {
        val current = _state.value
        if (current.isSaving || current.completedResult != null) return false
        val previous = current.step.previous() ?: return false
        _state.update { it.copy(step = previous) }
        return true
    }

    /** Skip link (every step): persist partial answers and exit. */
    fun skip() {
        val current = _state.value
        if (current.isSaving || current.completedResult != null) return
        finish(viaSkip = true)
    }

    private fun finish(viaSkip: Boolean) {
        val result = OnboardingLogic.toResult(_state.value.draft)
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                settingsRepository.completeOnboarding(
                    goal = result.goal,
                    experience = result.experience,
                    equipment = result.equipment,
                    units = result.units,
                    routineId = result.routineId,
                    routineName = result.routineName,
                    bodyweightKg = result.bodyweightKg,
                    heightCm = result.heightCm
                )
                // Best-effort: the kg value is already in settings, so a
                // failed metric write must not trap the user in onboarding.
                val bodyweightKg = result.bodyweightKg
                if (bodyweightKg != null && bodyMetricRepository != null) {
                    try {
                        bodyMetricRepository.add(
                            type = BodyMetricType.WEIGHT,
                            value = bodyweightKg,
                            recordedAt = System.currentTimeMillis(),
                            notes = "Onboarding"
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Settings copy remains the fallback record.
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // DataStore write failed (disk full etc.): still let the
                // user in; onboardingCompleted simply stays false and the
                // flow will show again next launch rather than dead-ending.
            }
            _state.update {
                it.copy(
                    isSaving = false,
                    completedResult = result,
                    completedViaSkip = viaSkip
                )
            }
        }
    }

    private fun updateDraft(transform: (OnboardingDraft) -> OnboardingDraft) {
        _state.update { state ->
            if (state.isSaving || state.completedResult != null) state
            else state.copy(draft = transform(state.draft))
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(OnboardingViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    val appContext = context.applicationContext
                    return OnboardingViewModel(
                        settingsRepository = SettingsRepository(appContext),
                        bodyMetricRepository = BodyMetricRepository(
                            GymCoachDatabase.get(appContext).bodyMetricDao()
                        )
                    ) as T
                }
            }
    }
}
