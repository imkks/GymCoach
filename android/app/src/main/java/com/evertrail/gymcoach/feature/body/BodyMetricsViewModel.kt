package com.evertrail.gymcoach.feature.body

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.BodyMetricEntity
import com.evertrail.gymcoach.data.BodyMetricMath
import com.evertrail.gymcoach.data.BodyMetricRepository
import com.evertrail.gymcoach.data.BodyMetricType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BodyMetricsUiState(
    val selectedType: BodyMetricType = BodyMetricType.WEIGHT,
    /** Entries of [selectedType], newest recorded first. */
    val entries: List<BodyMetricEntity> = emptyList(),
    /** Newest entry per type; types never logged are absent. */
    val latestPerType: Map<BodyMetricType, BodyMetricEntity> = emptyMap(),
    /** Latest-minus-previous per type, for summary-card deltas. */
    val deltaVsPreviousPerType: Map<BodyMetricType, Double> = emptyMap(),
    /** Weight entries oldest first, for the trend chart. */
    val weightTrend: List<BodyMetricEntity> = emptyList(),
    /** Selected type: latest minus previous entry, null if < 2 entries. */
    val selectedDeltaVsPrevious: Double? = null,
    /** Selected type: latest minus baseline 30 days ago, null if none. */
    val selectedDeltaVs30Days: Double? = null,
    /** Weight: latest minus baseline 30 days ago, null if none. */
    val weightDeltaVs30Days: Double? = null,
    val isLoading: Boolean = true
) {
    val hasAnyEntries: Boolean get() = latestPerType.isNotEmpty()
}

/**
 * Body metrics (Batch 3): observes all entries and derives the selected
 * type's history, per-type latest values/deltas, and the weight trend via
 * [BodyMetricMath]. Follows [com.evertrail.gymcoach.feature.train.TrainViewModel]'s
 * AndroidViewModel + repository-factory pattern, so the coordinator can
 * instantiate it with the default `viewModel()` factory.
 */
class BodyMetricsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = BodyMetricRepository.create(application)

    private val _state = MutableStateFlow(BodyMetricsUiState())
    val state: StateFlow<BodyMetricsUiState> = _state.asStateFlow()

    /** Latest full list from the repository; derived state rebuilds from it. */
    private var allEntries: List<BodyMetricEntity> = emptyList()

    init {
        viewModelScope.launch {
            repository.all.collect { entries ->
                allEntries = entries
                publish(isLoading = false)
            }
        }
    }

    fun selectType(type: BodyMetricType) {
        _state.update { it.copy(selectedType = type) }
        publish()
    }

    /** Adds an entry; invalid (non-positive/non-finite) values are ignored. */
    fun addEntry(
        type: BodyMetricType,
        value: Double,
        recordedAt: Long,
        notes: String = ""
    ) {
        if (!value.isFinite() || value <= 0.0) return
        viewModelScope.launch { repository.add(type, value, recordedAt, notes) }
    }

    /** Updates [entry]'s value/date/notes; invalid values are ignored. */
    fun updateEntry(
        entry: BodyMetricEntity,
        value: Double,
        recordedAt: Long,
        notes: String
    ) {
        if (!value.isFinite() || value <= 0.0) return
        viewModelScope.launch { repository.update(entry, value, recordedAt, notes) }
    }

    fun deleteEntry(entry: BodyMetricEntity) {
        viewModelScope.launch { repository.delete(entry.id) }
    }

    private fun publish(isLoading: Boolean = _state.value.isLoading) {
        val selected = _state.value.selectedType
        val now = System.currentTimeMillis()
        _state.value = _state.value.copy(
            entries = BodyMetricMath.entriesForType(allEntries, selected),
            latestPerType = BodyMetricMath.latestPerType(allEntries),
            deltaVsPreviousPerType = BodyMetricType.entries.mapNotNull { type ->
                BodyMetricMath.deltaVsPrevious(allEntries, type)?.let { type to it }
            }.toMap(),
            weightTrend = BodyMetricMath.trendPoints(allEntries),
            selectedDeltaVsPrevious = BodyMetricMath.deltaVsPrevious(allEntries, selected),
            selectedDeltaVs30Days = BodyMetricMath.deltaVsDaysAgo(allEntries, selected, now = now),
            weightDeltaVs30Days = BodyMetricMath.deltaVsDaysAgo(
                allEntries, BodyMetricType.WEIGHT, now = now
            ),
            isLoading = isLoading
        )
    }
}
