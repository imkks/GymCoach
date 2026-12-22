package com.evertrail.gymcoach.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import java.text.DateFormat
import java.util.Calendar

private data class ReminderDay(val isoDay: Int, val shortLabel: String, val fullName: String)

/** ISO day-of-week (Mon = 1 .. Sun = 7), matching persisted settings. */
private val REMINDER_DAYS = listOf(
    ReminderDay(1, "M", "Monday"),
    ReminderDay(2, "T", "Tuesday"),
    ReminderDay(3, "W", "Wednesday"),
    ReminderDay(4, "T", "Thursday"),
    ReminderDay(5, "F", "Friday"),
    ReminderDay(6, "S", "Saturday"),
    ReminderDay(7, "S", "Sunday")
)

/**
 * Workout reminder settings (Batch 7): enable toggle, training-day chips,
 * and reminder time. Pure UI over callbacks — the coordinator persists via
 * SettingsRepository and re-syncs WorkManager (WorkoutReminders.sync) on
 * every change; disabling must cancel scheduled work.
 *
 * POST_NOTIFICATIONS is requested only here, only when the user turns
 * reminders on (Android 13+), and only if not already granted. Denying it
 * leaves reminders off — the toggle never shows "on" for notifications
 * that cannot be delivered.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderSettingsCard(
    enabled: Boolean,
    days: Set<Int>,
    hour: Int,
    minute: Int,
    onEnabledChange: (Boolean) -> Unit,
    onDaysChange: (Set<Int>) -> Unit,
    onTimeChange: (hour: Int, minute: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }

    fun notificationsGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDenied = false
            onEnabledChange(true)
        } else {
            permissionDenied = true
        }
    }

    GymCard(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "WORKOUT REMINDERS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = GymColors.Primary
                )
                Text(
                    text = "A nudge on your training days. Timing is " +
                        "approximate — Android may deliver it a few minutes " +
                        "late to save battery.",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { turnOn ->
                    when {
                        !turnOn -> onEnabledChange(false)
                        notificationsGranted() -> {
                            permissionDenied = false
                            onEnabledChange(true)
                        }
                        else -> permissionLauncher.launch(
                            Manifest.permission.POST_NOTIFICATIONS
                        )
                    }
                }
            )
        }

        if (permissionDenied && !enabled) {
            StatusBanner(
                text = "Notifications are off for GymCoach, so reminders " +
                    "can't be delivered. Allow notifications in system " +
                    "settings, then turn reminders on again.",
                tone = BannerTone.WARNING
            )
        } else if (enabled && !notificationsGranted()) {
            // Enabled earlier, permission revoked since: scheduled work is
            // kept (re-granting resumes delivery), but say so honestly.
            StatusBanner(
                text = "Reminders are on, but notifications are currently " +
                    "blocked for GymCoach in system settings.",
                tone = BannerTone.WARNING
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            REMINDER_DAYS.forEach { day ->
                val selected = day.isoDay in days
                val isLastSelectedDay = selected && days.size == 1
                Text(
                    text = day.shortLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = when {
                        selected -> GymColors.OnPrimary
                        enabled -> GymColors.OnSurface
                        else -> GymColors.OnSurfaceVariant.copy(alpha = 0.5f)
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) GymColors.Primary
                            else GymColors.SurfaceContainerHigh
                        )
                        .border(
                            1.dp,
                            if (selected) GymColors.Primary
                            else GymColors.OutlineVariant,
                            RoundedCornerShape(12.dp)
                        )
                        .toggleable(
                            value = selected,
                            enabled = enabled && !isLastSelectedDay,
                            role = Role.Checkbox
                        ) { nowSelected ->
                            onDaysChange(
                                if (nowSelected) days + day.isoDay
                                else days - day.isoDay
                            )
                        }
                        .semantics { contentDescription = day.fullName }
                        .padding(vertical = 12.dp)
                )
            }
        }
        if (enabled && days.size == 1) {
            Text(
                text = "At least one training day stays selected while " +
                    "reminders are on.",
                style = GymMono.Small,
                color = GymColors.OnSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Reminder time",
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) GymColors.OnSurface
                else GymColors.OnSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = formatReminderTime(hour, minute),
                style = GymMono.Small,
                color = GymColors.OnSurface
            )
            GymPillChip(
                label = "Change",
                selected = false,
                enabled = enabled,
                onClick = { showTimePicker = true },
                modifier = Modifier.heightIn(min = 40.dp)
            )
        }
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = hour.coerceIn(0, 23),
            initialMinute = minute.coerceIn(0, 59),
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Reminder time") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onTimeChange(timePickerState.hour, timePickerState.minute)
                        showTimePicker = false
                    }
                ) { Text("Set") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            }
        )
    }
}

/** Locale-aware short time, e.g. "5:30 PM" or "17:30". */
private fun formatReminderTime(hour: Int, minute: Int): String {
    val calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
        set(Calendar.MINUTE, minute.coerceIn(0, 59))
        set(Calendar.SECOND, 0)
    }
    return DateFormat.getTimeInstance(DateFormat.SHORT).format(calendar.time)
}
