package com.evertrail.gymcoach.ui.components

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.widget.ImageView
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.evertrail.gymcoach.media.CloudflareMediaManager
import com.evertrail.gymcoach.tracker.CloudflareMediaConfig
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Renders an exercise demo still (WebP/GIF/PNG/JPG) AND muted looping MP4 clip downloaded
 * & cached from Cloudflare R2 using Android's native ImageDecoder + VideoView (zero extra deps).
 */
@Composable
fun ExerciseMediaBanner(
    def: ExerciseDef,
    config: CloudflareMediaConfig,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hasVideo = remember(def.videoPath, config.baseUrl) {
        CloudflareMediaManager.resolveVideoUrl(def, config) != null
    }
    var playClip by remember(def.id, hasVideo) { mutableStateOf(hasVideo) }
    var drawable by remember(def.id, def.mediaPath, config.baseUrl) { mutableStateOf<Drawable?>(null) }
    var videoFile by remember(def.id, def.videoPath, config.baseUrl) { mutableStateOf<File?>(null) }
    var loading by remember(def.id, def.mediaPath, def.videoPath, config.baseUrl) { mutableStateOf(false) }

    LaunchedEffect(def.id, def.mediaPath, def.videoPath, config.baseUrl) {
        val mediaUrl = CloudflareMediaManager.resolveMediaUrl(def, config)
        val vidUrl = CloudflareMediaManager.resolveVideoUrl(def, config)
        if (mediaUrl == null && vidUrl == null) {
            drawable = null
            videoFile = null
            return@LaunchedEffect
        }
        loading = true
        // Fetch fast WebP still first for instant preview
        val still = CloudflareMediaManager.fetchMediaFile(context, def, config)
        if (still != null) {
            drawable = withContext(Dispatchers.IO) {
                runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(still)) }.getOrNull()
            }
        }
        // Then fetch looping MP4 clip in background
        if (vidUrl != null) {
            videoFile = CloudflareMediaManager.fetchVideoFile(context, def, config)
        }
        loading = false
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(205.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(GymColors.SurfaceContainerLowest)
            .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        val vf = videoFile
        val current = drawable
        when {
            playClip && vf != null -> {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setOnPreparedListener { mp ->
                                mp.isLooping = true
                                mp.setVolume(0f, 0f)
                                start()
                            }
                            setVideoURI(Uri.fromFile(vf))
                        }
                    },
                    update = { vv ->
                        val desired = Uri.fromFile(vf)
                        if (vv.tag != desired.toString()) {
                            vv.tag = desired.toString()
                            vv.setVideoURI(desired)
                        }
                        if (!vv.isPlaying) vv.start()
                    },
                    modifier = Modifier.fillMaxSize().padding(4.dp)
                )
            }
            current != null -> {
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        }
                    },
                    update = { iv ->
                        iv.setImageDrawable(current)
                        if (current is AnimatedImageDrawable) {
                            current.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                            current.start()
                        }
                    },
                    modifier = Modifier.fillMaxSize().padding(8.dp)
                )
            }
            loading -> {
                CircularProgressIndicator(color = GymColors.Primary, modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }
            else -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(GymIcons.Dumbbell, contentDescription = null, tint = GymColors.Primary.copy(alpha = 0.7f), modifier = Modifier.size(32.dp))
                    Text(
                        text = "${def.primaryMuscle.label} • ${def.equipment.label}",
                        style = MaterialTheme.typography.labelLarge,
                        color = GymColors.OnSurface
                    )
                    Text(
                        text = if (config.baseUrl.isBlank()) {
                            "Set Cloudflare R2 URL in Profile Lab to stream demo media"
                        } else {
                            "Media not cached yet (offline or missing file)"
                        },
                        style = GymMono.XSmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
        }

        if (vf != null && current != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(GymColors.SurfaceContainer.copy(alpha = 0.88f))
                    .border(1.dp, GymColors.OutlineVariant, CircleShape)
                    .clickable { playClip = !playClip }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (playClip) "Still" else "Play Clip",
                    style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold),
                    color = GymColors.Primary
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseDetailDialog(
    def: ExerciseDef,
    mediaConfig: CloudflareMediaConfig,
    stickyNote: String,
    bestE1rm: Double?,
    latestFormScore: Int?,
    onSaveStickyNote: (String) -> Unit,
    onStartFormCheck: ((live: Boolean) -> Unit)?,
    onDismiss: () -> Unit
) {
    var noteDraft by remember(def.id, stickyNote) { mutableStateOf(stickyNote) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GymCard(
            containerColor = GymColors.SurfaceContainer,
            modifier = Modifier.fillMaxWidth(0.94f).heightIn(max = 720.dp)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(def.name, style = MaterialTheme.typography.titleLarge, color = GymColors.OnSurface)
                        Text(
                            "${def.primaryMuscle.label} • ${def.equipment.label}" +
                                if (def.isCompound) " • Compound" else " • Isolation",
                            style = GymMono.XSmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                    GymIconCircleButton(icon = GymIcons.Close, contentDescription = "Close", onClick = onDismiss, size = 32.dp)
                }

                ExerciseMediaBanner(def = def, config = mediaConfig)

                // Stats pills
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (bestE1rm != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(GymColors.PrimaryContainer)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = String.format(Locale.US, "Best e1RM %.1f kg", bestE1rm),
                                style = GymMono.XSmall,
                                color = GymColors.Primary
                            )
                        }
                    }
                    if (latestFormScore != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(GymColors.SurfaceContainerHigh)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Latest Form $latestFormScore/100", style = GymMono.XSmall, color = scoreAccentColor(latestFormScore))
                        }
                    }
                }

                if (def.secondaryMuscles.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        def.secondaryMuscles.forEach { m ->
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(GymColors.SurfaceContainerLow)
                                    .border(1.dp, GymColors.OutlineVariant, CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text("Secondary: ${m.label}", style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                            }
                        }
                    }
                }

                if (def.instructions.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Technique Cues", style = MaterialTheme.typography.labelLarge, color = GymColors.OnSurface)
                        def.instructions.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. $step",
                                style = MaterialTheme.typography.bodySmall,
                                color = GymColors.OnSurfaceVariant
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    label = { Text("Sticky Setup Note (pin height, grip, belt)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GymSecondaryButton(
                        text = "Save Note",
                        onClick = { onSaveStickyNote(noteDraft.trim()) },
                        modifier = Modifier.weight(1f)
                    )
                    if (onStartFormCheck != null && def.posePresetKey != null) {
                        GymPrimaryButton(
                            text = "Live Check",
                            icon = GymIcons.Videocam,
                            onClick = {
                                onSaveStickyNote(noteDraft.trim())
                                onStartFormCheck(true)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
