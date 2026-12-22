package com.evertrail.gymcoach.tracker

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.evertrail.gymcoach.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.util.Locale

/** Shared bus so lockscreen notification actions (-15s/+15s/Skip) and completion glow stay synced with Compose UI. */
object RestTimerBus {
    private val _updates = MutableSharedFlow<Pair<Boolean, ActiveRestTimer?>>(extraBufferCapacity = 4)
    val updates: SharedFlow<Pair<Boolean, ActiveRestTimer?>> = _updates

    private val _completedTicks = MutableSharedFlow<Pair<Long, String>>(extraBufferCapacity = 4)
    val completedTicks: SharedFlow<Pair<Long, String>> = _completedTicks

    fun emitTimer(timer: ActiveRestTimer?) {
        _updates.tryEmit(true to timer)
    }

    fun emitCompleted(exerciseName: String) {
        _completedTicks.tryEmit(System.currentTimeMillis() to exerciseName)
    }
}

/**
 * AlarmManager fallback receiver: fires the rest alert and glow event even if OEM Doze
 * throttled the ForegroundService coroutine tick loop while the screen was off.
 */
class RestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val exName = intent.getStringExtra(RestTimerService.EXTRA_EX_NAME).orEmpty()
        val mode = RestAlarmMode.fromName(intent.getStringExtra(RestTimerService.EXTRA_ALARM_MODE))
        RestTimerService.ensureChannels(context)
        RestTimerService.postCompletionNotification(context, exName, mode)
        RestTimerBus.emitCompleted(exName)
        RestTimerBus.emitTimer(null)
        context.stopService(Intent(context, RestTimerService::class.java))
    }
}

/**
 * 3-channel Android Foreground Rest Timer service (modeled on GymMane's RestAlarm):
 * - gymcoach_rest_ongoing: silent live countdown notification
 * - gymcoach_rest_loud:    USAGE_ALARM audio channel for screen-off gyms
 * - gymcoach_rest_quiet:   standard subtle notification chime
 * - gymcoach_rest_vibrate: silent audio + custom haptic pattern
 */
class RestTimerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickJob: Job? = null
    private var currentTimer: ActiveRestTimer? = null
    private var alarmMode: RestAlarmMode = RestAlarmMode.LOUD

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_MINUS_15 -> adjustTimer(-15)
            ACTION_PLUS_15 -> adjustTimer(15)
            ACTION_SKIP -> {
                cancelExactAlarm(this)
                RestTimerBus.emitTimer(null)
                stopSelfClean()
            }
            ACTION_STOP -> {
                cancelExactAlarm(this)
                stopSelfClean()
            }
            ACTION_SYNC -> {
                val endsAt = intent.getLongExtra(EXTRA_ENDS_AT, 0L)
                val total = intent.getIntExtra(EXTRA_TOTAL_SEC, 90)
                val frozen = if (intent.hasExtra(EXTRA_FROZEN_SEC)) intent.getIntExtra(EXTRA_FROZEN_SEC, 0) else null
                val name = intent.getStringExtra(EXTRA_EX_NAME).orEmpty()
                alarmMode = RestAlarmMode.fromName(intent.getStringExtra(EXTRA_ALARM_MODE))
                currentTimer = ActiveRestTimer(endsAt, total, frozen, name)
                if (frozen != null) cancelExactAlarm(this)
                else scheduleExactAlarm(this, endsAt, name, alarmMode)
                startOrUpdateForeground(currentTimer!!)
                startTickLoop()
            }
        }
        return START_NOT_STICKY
    }

    private fun adjustTimer(deltaSec: Int) {
        val t = currentTimer ?: return
        val now = System.currentTimeMillis()
        val rem = (t.remainingSeconds(now) + deltaSec).coerceAtLeast(1)
        val updated = if (t.isPaused) {
            t.copy(frozenRemainingSec = rem)
        } else {
            t.copy(endsAtEpochMs = now + rem * 1000L)
        }
        currentTimer = updated
        if (updated.isPaused) cancelExactAlarm(this)
        else scheduleExactAlarm(this, updated.endsAtEpochMs, updated.exerciseName, alarmMode)
        RestTimerBus.emitTimer(updated)
        startOrUpdateForeground(updated)
    }

    private fun startTickLoop() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (true) {
                val t = currentTimer ?: break
                val rem = t.remainingSeconds(System.currentTimeMillis())
                if (t.isPaused) {
                    updateOngoingNotification(t, rem)
                    break
                }
                if (rem <= 0) {
                    cancelExactAlarm(this@RestTimerService)
                    postCompletionNotification(this@RestTimerService, t.exerciseName, alarmMode)
                    RestTimerBus.emitCompleted(t.exerciseName)
                    RestTimerBus.emitTimer(null)
                    stopSelfClean()
                    break
                }
                updateOngoingNotification(t, rem)
                delay(1000L)
            }
        }
    }

    private fun startOrUpdateForeground(timer: ActiveRestTimer) {
        val rem = timer.remainingSeconds(System.currentTimeMillis())
        val notif = buildOngoingNotification(timer, rem)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ONGOING_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ONGOING_ID, notif)
            }
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun updateOngoingNotification(timer: ActiveRestTimer, remSec: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ONGOING_ID, buildOngoingNotification(timer, remSec))
    }

    private fun buildOngoingNotification(timer: ActiveRestTimer, remSec: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        fun actionPi(action: String, code: Int): PendingIntent =
            PendingIntent.getService(
                this,
                code,
                Intent(this, RestTimerService::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

        val timeText = String.format(Locale.US, "%d:%02d", remSec / 60, remSec % 60)
        val title = if (timer.isPaused) "Rest Paused • $timeText" else "Rest • $timeText"
        val body = timer.exerciseName.ifBlank { "Next set coming up" }

        return NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(contentPi)
            .addAction(0, "-15s", actionPi(ACTION_MINUS_15, 1))
            .addAction(0, "+15s", actionPi(ACTION_PLUS_15, 2))
            .addAction(0, "Skip", actionPi(ACTION_SKIP, 3))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    private fun stopSelfClean() {
        tickJob?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        tickJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ONGOING = "gymcoach_rest_ongoing"
        private const val CHANNEL_LOUD = "gymcoach_rest_loud"
        private const val CHANNEL_QUIET = "gymcoach_rest_quiet"
        private const val CHANNEL_VIBRATE = "gymcoach_rest_vibrate"

        private const val NOTIF_ONGOING_ID = 4201
        private const val NOTIF_ALERT_ID = 4202

        const val ACTION_SYNC = "com.evertrail.gymcoach.REST_SYNC"
        const val ACTION_STOP = "com.evertrail.gymcoach.REST_STOP"
        const val ACTION_MINUS_15 = "com.evertrail.gymcoach.REST_MINUS_15"
        const val ACTION_PLUS_15 = "com.evertrail.gymcoach.REST_PLUS_15"
        const val ACTION_SKIP = "com.evertrail.gymcoach.REST_SKIP"

        private const val EXTRA_ENDS_AT = "ends_at"
        private const val EXTRA_TOTAL_SEC = "total_sec"
        private const val EXTRA_FROZEN_SEC = "frozen_sec"
        internal const val EXTRA_EX_NAME = "ex_name"
        internal const val EXTRA_ALARM_MODE = "alarm_mode"
        private const val ALARM_REQ_CODE = 4209

        fun isHeadphonesConnected(context: Context): Boolean {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { dev ->
                dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
        }

        internal fun postCompletionNotification(context: Context, exerciseName: String, mode: RestAlarmMode) {
            // Headphone-aware routing: soften LOUD speaker blast to quiet chime when earbuds are connected.
            val effectiveChannel = when {
                mode == RestAlarmMode.VIBRATE -> CHANNEL_VIBRATE
                mode == RestAlarmMode.QUIET -> CHANNEL_QUIET
                isHeadphonesConnected(context) -> CHANNEL_QUIET
                else -> CHANNEL_LOUD
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentPi = PendingIntent.getActivity(
                context, 10, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val builder = NotificationCompat.Builder(context, effectiveChannel)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Rest Complete — Time to Lift!")
                .setContentText(exerciseName.ifBlank { "Start your next working set." })
                .setAutoCancel(true)
                .setContentIntent(contentPi)
                .setPriority(if (effectiveChannel == CHANNEL_LOUD) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_ALARM)

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            runCatching { nm.notify(NOTIF_ALERT_ID, builder.build()) }
        }

        private fun alarmPendingIntent(context: Context, exName: String, mode: RestAlarmMode): PendingIntent {
            val i = Intent(context, RestAlarmReceiver::class.java).apply {
                putExtra(EXTRA_EX_NAME, exName)
                putExtra(EXTRA_ALARM_MODE, mode.name)
            }
            return PendingIntent.getBroadcast(
                context, ALARM_REQ_CODE, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        fun scheduleExactAlarm(context: Context, endsAtMs: Long, exName: String, mode: RestAlarmMode) {
            if (endsAtMs <= System.currentTimeMillis()) return
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = alarmPendingIntent(context, exName, mode)
            runCatching {
                val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
                if (canExact) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAtMs, pi)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAtMs, pi)
                }
            }
        }

        fun cancelExactAlarm(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val i = Intent(context, RestAlarmReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context, ALARM_REQ_CODE, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
            )
            if (pi != null) {
                runCatching { am.cancel(pi) }
                pi.cancel()
            }
        }

        fun ensureChannels(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ongoing = NotificationChannel(
                CHANNEL_ONGOING, "Rest Countdown", NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            val loudSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val loud = NotificationChannel(
                CHANNEL_LOUD, "Rest Complete (Loud Alarm)", NotificationManager.IMPORTANCE_HIGH
            ).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 350, 150, 350, 150, 500)
                setSound(
                    loudSound,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                )
            }
            val quiet = NotificationChannel(
                CHANNEL_QUIET, "Rest Complete (Quiet Chime)", NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 150)
            }
            val vibrate = NotificationChannel(
                CHANNEL_VIBRATE, "Rest Complete (Vibrate Only)", NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 220, 120, 220, 120, 350)
            }
            nm.createNotificationChannels(listOf(ongoing, loud, quiet, vibrate))
        }

        fun sync(context: Context, timer: ActiveRestTimer?, mode: RestAlarmMode) {
            try {
                if (timer == null || timer.remainingSeconds() <= 0) {
                    cancelExactAlarm(context)
                    context.stopService(Intent(context, RestTimerService::class.java))
                    return
                }
                val i = Intent(context, RestTimerService::class.java).apply {
                    action = ACTION_SYNC
                    putExtra(EXTRA_ENDS_AT, timer.endsAtEpochMs)
                    putExtra(EXTRA_TOTAL_SEC, timer.totalSeconds)
                    if (timer.frozenRemainingSec != null) putExtra(EXTRA_FROZEN_SEC, timer.frozenRemainingSec)
                    putExtra(EXTRA_EX_NAME, timer.exerciseName)
                    putExtra(EXTRA_ALARM_MODE, mode.name)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(i)
                } else {
                    context.startService(i)
                }
            } catch (_: Exception) {
                // Gracefully degrade to in-app countdown if background FGS start is restricted
            }
        }
    }
}
