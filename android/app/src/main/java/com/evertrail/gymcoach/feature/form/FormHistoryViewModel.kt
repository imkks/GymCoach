package com.evertrail.gymcoach.feature.form

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.data.FormAnalysisRepository
import com.evertrail.gymcoach.domain.FormHistory
import com.evertrail.gymcoach.domain.FormHistorySummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

data class FormHistoryUiState(
    /** Past analyses for the exercise, newest first. */
    val analyses: List<FormAnalysisEntity> = emptyList(),
    /** Aggregate stats over [analyses]; count is 0 when there are none. */
    val summary: FormHistorySummary = FormHistory.summarize(emptyList()),
    val isLoading: Boolean = true
)

/**
 * Form history for one exercise (Batch 4).
 *
 * Analyses are matched two ways, because a check can be recorded with a
 * catalog [exerciseId] (launched from the exercise detail or a logged set)
 * or with only a trainer preset [exerciseKey] (launched standalone from
 * the Live tab). When both are supplied the two streams are merged and
 * de-duplicated by analysis id, so a check recorded with both fields set
 * appears exactly once. Note the deliberate consequence: merging by preset
 * key also surfaces standalone checks for other exercises that share the
 * same preset (e.g. another squat variation) — they are the same movement
 * pattern and the same scoring, so they belong in the trend. When only one
 * identifier is supplied, only that stream is observed; with neither, the
 * history is simply empty.
 */
class FormHistoryViewModel(
    private val repository: FormAnalysisRepository,
    exerciseId: String?,
    exerciseKey: String?
) : ViewModel() {

    private val _state = MutableStateFlow(FormHistoryUiState())
    val state: StateFlow<FormHistoryUiState> = _state.asStateFlow()

    init {
        val id = exerciseId?.trim()?.takeIf { it.isNotEmpty() }
        val key = exerciseKey?.trim()?.takeIf { it.isNotEmpty() }
        val analysesFlow: Flow<List<FormAnalysisEntity>> = when {
            id != null && key != null -> combine(
                repository.observeForExerciseId(id),
                repository.observeForExerciseKey(key)
            ) { byId, byKey -> (byId + byKey).distinctBy { it.id } }
            id != null -> repository.observeForExerciseId(id)
            key != null -> repository.observeForExerciseKey(key)
            else -> flowOf(emptyList())
        }
        viewModelScope.launch {
            try {
                analysesFlow.collect { analyses ->
                    val sorted = analyses.sortedByDescending { it.createdAt }
                    _state.value = FormHistoryUiState(
                        analyses = sorted,
                        summary = FormHistory.summarize(sorted),
                        isLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Observation failed; settle on the empty state rather than
                // leaving the screen stuck in loading.
                _state.value = _state.value.copy(isLoading = false)
            }
        }
    }

    companion object {
        /**
         * [exerciseId] is the catalog exercise id and [exerciseKey] its
         * trainer preset key (`ExerciseEntity.formPresetKey`); pass both
         * when available — see the class doc for how they are merged.
         */
        fun factory(
            context: Context,
            exerciseId: String?,
            exerciseKey: String?
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(FormHistoryViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return FormHistoryViewModel(
                        FormAnalysisRepository.create(context.applicationContext),
                        exerciseId = exerciseId,
                        exerciseKey = exerciseKey
                    ) as T
                }
            }
    }
}
