package com.evertrail.gymcoach.feature.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.evertrail.gymcoach.data.AppSettings
import com.evertrail.gymcoach.data.SettingsRepository
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Workout reminders (Batch 7): a single unique one-time WorkManager job
 * scheduled for the next selected day/time, which reschedules itself after
 * firing. One-time + self-reschedule (rather than periodic work) is what
 * lets arbitrary weekday sets and wall-clock times work.
 *
 * Deliberately no exact-alarm permission: WorkManager delivery is
 * approximate (Doze may defer it), which is fine for a training nudge and
 * avoids the SCHEDULE_EXACT_ALARM policy/permission burden. The settings
 * UI says as much.
 *
 * Permission-safety: this file never *requests* POST_NOTIFICATIONS (that
 * happens only from the settings toggle on Android 13+). If the permission
 * is missing/revoked when a reminder fires, the notification is skipped
 * silently and the next occurrence is still scheduled, so re-granting the
 * permission in system settings resumes reminders without re-toggling.
 */
object WorkoutReminders {

    const val CHANNEL_ID = "workout_reminders"
    private const val UNIQUE_WORK_NAME = "workout_reminder_next"
    private const val NOTIFICATION_ID = 7001

    /**
     * Make scheduled work match [settings]: enqueue the next occurrence
     * when reminders are enabled with at least one day selected, cancel
     * otherwise. Idempotent — safe to call on every settings change and on
     * app start (REPLACE recomputes the same next trigger).
     */
    fun sync(context: Context, settings: AppSettings) {
        val appContext = context.applicationContext
        if (!settings.reminderEnabled || settings.reminderDays.isEmpty()) {
            cancel(appContext)
            return
        }
        val now = System.currentTimeMillis()
        val nextTrigger = ReminderSchedule.nextTriggerMillis(
            nowMillis = now,
            days = settings.reminderDays,
            hour = settings.reminderHour,
            minute = settings.reminderMinute
        )
        if (nextTrigger == null) {
            cancel(appContext)
            return
        }
        ensureChannel(appContext)
        val request = OneTimeWorkRequestBuilder<WorkoutReminderWorker>()
            .setInitialDelay((nextTrigger - now).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            .addTag(UNIQUE_WORK_NAME)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /** Cancel any pending reminder. Does not touch persisted settings. */
    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Workout reminders",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "A nudge on your selected training days"
        }
        manager.createNotificationChannel(channel)
    }

    /** True when a notification posted now would actually be shown. */
    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    // Permission is checked via canPostNotifications() before posting;
    // lint cannot see through that helper.
    @SuppressLint("MissingPermission")
    internal fun postReminder(context: Context) {
        if (!canPostNotifications(context)) return
        ensureChannel(context)

        // Launch intent rather than naming MainActivity: keeps this worker
        // decoupled from the nav host and always opens the app entry point.
        val launchIntent = context.packageManager
            .getLaunchIntentForPackage(context.packageName)
            ?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            ?: return
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            // TODO(Batch 7 follow-up): branded monochrome notification icon
            // drawable; the launcher adaptive icon silhouettes to a blob.
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Time to train")
            .setContentText("Your workout is waiting — check Today for your next targets.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        // Permission was checked above; NotificationManagerCompat.notify is
        // additionally a no-op without it on Android 13+.
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }
}

/**
 * Fires one reminder, then schedules the next occurrence from the *stored*
 * settings (not stale input data), so a day/time change or a disable that
 * raced the enqueue is honoured. WorkManager persists the job across
 * reboot/process death; no boot receiver is needed.
 */
class WorkoutReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = try {
            SettingsRepository(applicationContext).settings.first()
        } catch (_: Exception) {
            // Settings unreadable: don't notify blind, and don't retry-loop;
            // the next settings change / app start re-syncs scheduling.
            return Result.success()
        }
        if (!settings.reminderEnabled || settings.reminderDays.isEmpty()) {
            // Disabled after enqueue (cancel should have caught this, but a
            // race must not produce a notification the user turned off).
            return Result.success()
        }
        WorkoutReminders.postReminder(applicationContext)
        // Schedule the following occurrence. nextTriggerMillis is strictly
        // after now, so this can never re-fire the occurrence just posted,
        // even if Doze delivered this run late.
        WorkoutReminders.sync(applicationContext, settings)
        return Result.success()
    }
}
