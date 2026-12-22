package com.evertrail.gymcoach.feature.readiness

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.ReadinessCheckInEntity
import com.evertrail.gymcoach.data.ReadinessRepository
import com.evertrail.gymcoach.domain.Readiness
import com.evertrail.gymcoach.domain.ReadinessBand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class ReadinessUiState(
    val today: ReadinessCheckInEntity? = null,
    /** 0..100, null until today's check-in exists. */
    val score: Int? = null,
    val band: ReadinessBand? = null,
    val suggestion: String? = null,
    /** Recent daily scores, newest first. */
    val recentScores: List<Int> = emptyList(),
    val isLoading: Boolean = true
)

/** Batch 7 readiness. AndroidViewModel so default `viewModel()` factory works. */
class ReadinessViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ReadinessRepository.create(application)

    private val _state = MutableStateFlow(ReadinessUiState())
    val state: StateFlow<ReadinessUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(repository.observeToday(), repository.observeRecent()) { today, recent ->
                val score = today?.let { Readiness.score(it.sleep, it.soreness, it.energy) }
                ReadinessUiState(
                    today = today,
                    score = score,
                    band = score?.let { Readiness.band(it) },
                    suggestion = score?.let { Readiness.suggestion(it) },
                    recentScores = recent.map {
                        Readiness.score(it.sleep, it.soreness, it.energy)
                    },
                    isLoading = false
                )
            }.collect { _state.value = it }
        }
    }

    fun save(sleep: Int, soreness: Int, energy: Int, notes: String = "") {
        viewModelScope.launch { repository.saveToday(sleep, soreness, energy, notes) }
    }
}
