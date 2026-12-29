package com.evertrail.gymcoach.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.BuildConfig
import com.evertrail.gymcoach.data.transfer.CoachingData
import com.evertrail.gymcoach.data.transfer.CoachingLabels
import com.evertrail.gymcoach.trainer.CameraViews
import com.evertrail.gymcoach.trainer.WorkoutResult
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.video.BenchmarkMetrics
import com.evertrail.gymcoach.video.PoseRecording
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CoachingDataExport(
    recording: PoseRecording?, result: WorkoutResult, benchmark: BenchmarkMetrics, catalogSlug: String?
) {
    if (recording == null) {
        Text("Reanalyze the clip to export joint positions. Only the five most recent sets retain them in memory.",
            style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val id = recording.id
    var open by rememberSaveable(id) { mutableStateOf(false) }
    var exercise by rememberSaveable(id) { mutableStateOf(catalogSlug ?: result.exercise) }
    var view by rememberSaveable(id) {
        mutableStateOf(CameraViews.normalize(result.selectedView) ?: CameraViews.normalize(result.view) ?: "unknown")
    }
    var count by rememberSaveable(id) { mutableStateOf("") }
    var feedback by rememberSaveable(id) { mutableStateOf("unrated") }
    var notes by rememberSaveable(id) { mutableStateOf("") }
    var message by remember(id) { mutableStateOf("") }
    var saving by remember(id) { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val labels = CoachingLabels(exercise, view, count.toIntOrNull(), feedback, notes)
        open = false
        saving = true
        scope.launch {
            message = try {
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri, "wt")
                        ?: error("Could not open the selected file.")
                    stream.bufferedWriter().use { writer ->
                        CoachingData.write(writer, BuildConfig.VERSION_NAME, recording, result, benchmark, catalogSlug, labels)
                    }
                }
                "Coaching data saved. Share the JSON file only with someone you trust."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                "Save failed. Try another location."
            } finally {
                saving = false
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GymSecondaryButton(
            text = if (saving) "Saving coaching data…" else "Save coaching data",
            onClick = { message = ""; open = true }, enabled = !saving, modifier = Modifier.fillMaxWidth()
        )
        Text(message.ifEmpty { "Add your count and form notes to a file for comparison." },
            style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Save this set") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val counter = recording.referenceCount
                Text(when {
                    counter?.notCountableReason != null -> "The app couldn't verify a count. Your own count is still useful."
                    counter != null && counter.countedReps != result.reps.size ->
                        "The app counted ${counter.countedReps} complete reps and compared ${result.reps.size} movements."
                    else -> "The app reported ${result.reps.size} reps. Check the exercise and camera view."
                })
                OutlinedTextField(
                    value = exercise, onValueChange = { exercise = it.take(100) },
                    label = { Text("Actual exercise and variant") }, singleLine = true
                )
                Text("Camera view")
                ChoiceRow(listOf("side", "front", "diagonal", "unknown").associateWith {
                    it.replaceFirstChar { c -> c.uppercaseChar() }
                }, view) { view = it }
                OutlinedTextField(
                    value = count, onValueChange = { value ->
                        if (value.length <= 3 && value.all { it in '0'..'9' }) count = value
                    },
                    label = { Text("Actual complete reps") },
                    supportingText = { Text("Use 0 for none. Leave blank if unknown.") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Text("How was the form feedback?")
                ChoiceRow(CoachingLabels.feedbackOptions, feedback) { feedback = it }
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it.take(1000) },
                    label = { Text("Corrections or notes") },
                    placeholder = { Text("Rep 4 at 12 s was partial. Rep 6 was missed.") },
                    minLines = 2, maxLines = 5
                )
                Text("The JSON includes joint coordinates, timing, tracking confidence, any back outline measurements, the report and your notes. It excludes video, images and file paths. Choose a private location. Nothing is sent to a coach automatically.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = exercise.isNotBlank(), onClick = {
                val name = exercise.lowercase().replace(Regex("[^a-z0-9]+"), "-").take(40)
                try {
                    save.launch("gymcoach-$name-$view-${id.take(8)}.json")
                } catch (_: android.content.ActivityNotFoundException) {
                    open = false
                    message = "No file picker is available."
                }
            }) { Text("Choose file") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }
    )
}

@Composable
private fun ChoiceRow(options: Map<String, String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (value, label) ->
            GymPillChip(label, selected == value, onClick = { onSelect(value) })
        }
    }
}
