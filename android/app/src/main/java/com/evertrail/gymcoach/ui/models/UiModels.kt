package com.evertrail.gymcoach.ui.models

import com.evertrail.gymcoach.llm.LlmCoachResponse
import com.evertrail.gymcoach.video.BenchmarkMetrics
import com.evertrail.gymcoach.video.WorkoutRunOutput

data class HistoryRow(
    val bench: BenchmarkMetrics,
    val exercise: String,
    val angleMode: String,
    val reps: Int,
    val score: Int?
)

data class AnalyzedSetRecord(
    val id: Long,
    val output: WorkoutRunOutput,
    val llmResp: LlmCoachResponse? = null,
    val sourceLabel: String = "Video",
    val catalogSlug: String? = null
)
