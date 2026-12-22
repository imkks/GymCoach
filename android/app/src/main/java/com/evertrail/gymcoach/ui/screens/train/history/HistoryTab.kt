package com.evertrail.gymcoach.ui.screens.train.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.core.units.UnitConverter
import com.evertrail.gymcoach.core.units.WeightUnit
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.MuscleGroup
import com.evertrail.gymcoach.tracker.RoutineTemplate
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryTab(
    history: List<WorkoutSession>,
    routines: List<RoutineTemplate>,
    catalog: List<ExerciseDef>,
    weightUnit: WeightUnit,
    onOpenSession: (String) -> Unit,
    onBackfillWorkout: () -> Unit
) {
    val catMap = remember(catalog) { catalog.associateBy { it.id } }
    var search by remember { mutableStateOf("") }
    var filterPrOnly by remember { mutableStateOf(false) }
    var filterFormOnly by remember { mutableStateOf(false) }
    var muscleFilter by remember { mutableStateOf<MuscleGroup?>(null) }
    var routineFilterId by remember { mutableStateOf<String?>(null) }
    var selectedDateKey by remember { mutableStateOf<String?>(null) }

    val calNow = remember { Calendar.getInstance() }
    var displayYear by remember { mutableIntStateOf(calNow.get(Calendar.YEAR)) }
    var displayMonth by remember { mutableIntStateOf(calNow.get(Calendar.MONTH)) }

    val dateKeyFmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val monthTitleFmt = remember { SimpleDateFormat("MMMM yyyy", Locale.US) }
    val rowDateFmt = remember { SimpleDateFormat("EEE, MMM d", Locale.US) }

    val workoutDays = remember(history) {
        history.map { dateKeyFmt.format(Date(it.startedAtMs)) }.toSet()
    }

    val filtered = remember(history, search, filterPrOnly, filterFormOnly, muscleFilter, routineFilterId, selectedDateKey, catMap) {
        history.sortedByDescending { it.startedAtMs }.filter { s ->
            if (selectedDateKey != null && dateKeyFmt.format(Date(s.startedAtMs)) != selectedDateKey) return@filter false
            if (filterPrOnly && s.totalPrCount() == 0) return@filter false
            if (filterFormOnly && s.avgFormScore() == null) return@filter false
            if (routineFilterId != null && s.routineId != routineFilterId) return@filter false
            if (muscleFilter != null) {
                val hasMuscle = s.exercises.any { ex ->
                    val d = catMap[ex.exerciseId]
                    d != null && (d.primaryMuscle == muscleFilter || muscleFilter in d.secondaryMuscles)
                }
                if (!hasMuscle) return@filter false
            }
            if (search.isBlank()) true
            else {
                s.name.contains(search, ignoreCase = true) ||
                    s.notes.contains(search, ignoreCase = true) ||
                    s.exercises.any { ex -> (catMap[ex.exerciseId]?.name ?: ex.exerciseId).contains(search, ignoreCase = true) }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Month Calendar Grid Card
        val monthCal = remember(displayYear, displayMonth) {
            Calendar.getInstance().apply {
                clear()
                set(displayYear, displayMonth, 1)
            }
        }
        val daysInMonth = monthCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val firstDowOffset = (monthCal.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7

        GymCard(containerColor = GymColors.SurfaceContainerLow, contentPadding = PaddingValues(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "‹",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface,
                    modifier = Modifier.clickable {
                        if (displayMonth == 0) { displayMonth = 11; displayYear -= 1 } else displayMonth -= 1
                    }.padding(horizontal = 10.dp, vertical = 2.dp)
                )
                Text(monthTitleFmt.format(monthCal.time), style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                Text(
                    text = "›",
                    style = MaterialTheme.typography.titleLarge,
                    color = GymColors.OnSurface,
                    modifier = Modifier.clickable {
                        if (displayMonth == 11) { displayMonth = 0; displayYear += 1 } else displayMonth += 1
                    }.padding(horizontal = 10.dp, vertical = 2.dp)
                )
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach { d ->
                    Text(d, style = GymMono.XSmall, color = GymColors.OnSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }

            val totalCells = firstDowOffset + daysInMonth
            val rows = (totalCells + 6) / 7
            for (r in 0 until rows) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (c in 0 until 7) {
                        val dayNum = r * 7 + c - firstDowOffset + 1
                        if (dayNum !in 1..daysInMonth) {
                            Spacer(Modifier.weight(1f).height(32.dp))
                        } else {
                            val key = String.format(Locale.US, "%04d-%02d-%02d", displayYear, displayMonth + 1, dayNum)
                            val hasWorkout = key in workoutDays
                            val isSelected = selectedDateKey == key
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when {
                                            isSelected -> GymColors.Primary
                                            hasWorkout -> GymColors.PrimaryContainer
                                            else -> Color.Transparent
                                        }
                                    )
                                    .clickable { selectedDateKey = if (isSelected) null else key },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$dayNum",
                                    style = GymMono.XSmall.copy(fontWeight = if (hasWorkout || isSelected) FontWeight.Bold else FontWeight.Normal),
                                    color = when {
                                        isSelected -> GymColors.OnPrimary
                                        hasWorkout -> GymColors.Primary
                                        else -> GymColors.OnSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Backfill Button + Search
        GymPrimaryButton(
            text = "+ Backfill Paper Workout",
            icon = GymIcons.Add,
            onClick = onBackfillWorkout,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search sessions, exercises, notes...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        // Filter Chips
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (selectedDateKey != null) {
                GymPillChip("$selectedDateKey ×", selected = true, onClick = { selectedDateKey = null })
            }
            GymPillChip("PRs Only", selected = filterPrOnly, onClick = { filterPrOnly = !filterPrOnly })
            GymPillChip("Form Checked", selected = filterFormOnly, onClick = { filterFormOnly = !filterFormOnly })
            GymPillChip(
                label = muscleFilter?.let { "Muscle: ${it.label}" } ?: "Muscle: All",
                selected = muscleFilter != null,
                onClick = {
                    val all = MuscleGroup.entries
                    muscleFilter = when (muscleFilter) {
                        null -> all.first()
                        all.last() -> null
                        else -> all[all.indexOf(muscleFilter) + 1]
                    }
                }
            )
            if (routines.isNotEmpty()) {
                GymPillChip(
                    label = routineFilterId?.let { id -> routines.firstOrNull { it.id == id }?.name ?: "Routine" } ?: "Routine: All",
                    selected = routineFilterId != null,
                    onClick = {
                        val ids = listOf<String?>(null) + routines.map { it.id }
                        val idx = ids.indexOf(routineFilterId).coerceAtLeast(0)
                        routineFilterId = ids[(idx + 1) % ids.size]
                    }
                )
            }
        }

        Text("${filtered.size} workouts", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)

        if (filtered.isEmpty()) {
            GymCard(containerColor = GymColors.SurfaceContainerLow) {
                Text("No matching workouts yet.", style = MaterialTheme.typography.bodyMedium, color = GymColors.OnSurfaceVariant)
            }
        } else {
            filtered.forEach { sess ->
                val prs = sess.totalPrCount()
                val avgForm = sess.avgFormScore()
                GymCard(
                    containerColor = GymColors.SurfaceContainerLow,
                    onClick = { onOpenSession(sess.id) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = sess.name + if (sess.isDeload) " (Deload)" else "",
                                style = MaterialTheme.typography.titleMedium,
                                color = GymColors.OnSurface
                            )
                            Text(
                                text = "${rowDateFmt.format(Date(sess.startedAtMs))} • ${sess.durationMinutes()} min • ${sess.totalCompletedWorkingSets()} sets",
                                style = GymMono.XSmall,
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = UnitConverter.formatWeight(sess.totalVolumeKg(), weightUnit),
                                style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                                color = GymColors.OnSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (prs > 0) Text("$prs PR", style = GymMono.XSmall, color = GymColors.Warning)
                                if (avgForm != null) Text("Form $avgForm", style = GymMono.XSmall, color = GymColors.Primary)
                            }
                        }
                    }
                }
            }
        }
    }
}
