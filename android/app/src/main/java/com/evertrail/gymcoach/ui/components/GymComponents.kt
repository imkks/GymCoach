package com.evertrail.gymcoach.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.trainer.PoseTrack
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.tabular
import com.evertrail.gymcoach.video.KeyframeSnapshot
import java.util.Locale
import kotlin.math.min

/** Shared COCO-17 skeleton bone pairs matching engine/schema.py. */
val SKELETON_BONES: List<Pair<Int, Int>> = listOf(
    5 to 6, 5 to 7, 7 to 9, 6 to 8, 8 to 10,
    5 to 11, 6 to 12, 11 to 12,
    11 to 13, 13 to 15, 12 to 14, 14 to 16,
    0 to 5, 0 to 6
)

enum class AppTab(val label: String, val icon: ImageVector) {
    HOME("Home", GymIcons.Home),
    TRAIN("Train", GymIcons.Dumbbell),
    LIVE("Live", GymIcons.Videocam),
    PROGRESS("Progress", GymIcons.Chart),
    PROFILE("Profile", GymIcons.Profile)
}

object ExerciseDisplayNames {
    fun labelFor(key: String): String = when (key) {
        "auto" -> "Auto"
        "squat" -> "Squat"
        "squat_front" -> "Squat (Front)"
        "deadlift" -> "Deadlift / RDL"
        "curl" -> "Bicep Curl"
        "pushup" -> "Push-Up"
        "press" -> "Overhead Press"
        "row" -> "Bent-Over Row"
        "pullup" -> "Pull-Up"
        "lunge" -> "Lunge"
        "lateral_raise" -> "Lateral Raise"
        "bench" -> "Bench Press"
        "rdl" -> "Romanian Deadlift"
        "hip_thrust" -> "Hip Thrust"
        "lat_pulldown" -> "Lat Pulldown"
        "tricep_pushdown" -> "Triceps Pushdown"
        "calf_raise" -> "Calf Raise"
        else -> key.replace('_', ' ').split(' ')
            .joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
    }
}

@Composable
fun GymCard(
    modifier: Modifier = Modifier,
    containerColor: Color = GymColors.SurfaceContainer,
    borderColor: Color = GymColors.OutlineVariant,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val baseModifier = if (onClick != null) {
        modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    } else modifier

    Surface(
        modifier = baseModifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun GymPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    containerColor: Color = GymColors.Primary,
    contentColor: Color = GymColors.OnPrimary
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = GymColors.SurfaceContainerHigh,
            disabledContentColor = GymColors.OnSurfaceVariant.copy(alpha = 0.5f)
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GymSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = GymColors.SurfaceContainerHigh,
            contentColor = GymColors.OnSurface,
            disabledContainerColor = GymColors.SurfaceContainerLow,
            disabledContentColor = GymColors.OnSurfaceVariant.copy(alpha = 0.45f)
        ),
        border = BorderStroke(1.dp, GymColors.OutlineVariant),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GymPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true
) {
    val targetBg = when {
        !enabled -> GymColors.SurfaceContainerLow
        selected -> GymColors.Primary
        else -> GymColors.SurfaceContainerHigh
    }
    val targetFg = when {
        !enabled -> GymColors.OnSurfaceVariant.copy(alpha = 0.5f)
        selected -> GymColors.OnPrimary
        else -> GymColors.OnSurface
    }
    val targetBorder = when {
        !enabled -> GymColors.OutlineVariant
        selected -> GymColors.Primary
        else -> GymColors.OutlineVariant
    }
    val animSpec = tween<Color>(GymMotion.STATE_CHANGE_MS, easing = GymMotion.EaseStateChange)
    val bg by animateColorAsState(targetValue = targetBg, animationSpec = animSpec, label = "chipBg")
    val fg by animateColorAsState(targetValue = targetFg, animationSpec = animSpec, label = "chipFg")
    val border by animateColorAsState(targetValue = targetBorder, animationSpec = animSpec, label = "chipBorder")

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GymIconCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    containerColor: Color = GymColors.SurfaceContainerHigh,
    iconTint: Color = GymColors.OnSurface,
    borderColor: Color = GymColors.OutlineVariant
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, borderColor, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
    }
}

fun scoreAccentColor(score: Int?): Color = when {
    score == null -> GymColors.OutlineVariant
    score >= 85 -> GymColors.Primary
    score >= 70 -> GymColors.Warning
    else -> GymColors.Error
}

@Composable
fun ScoreRing(
    score: Int?,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    strokeWidth: Dp = 5.dp,
    showDenominator: Boolean = false
) {
    val activeColor = scoreAccentColor(score)
    val targetSweep = ((score ?: 0).coerceIn(0, 100) / 100f) * 360f
    val animatedSweep by animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = tween(durationMillis = 450, easing = GymMotion.EaseSurfaceEnter),
        label = "scoreSweep"
    )

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = GymColors.SurfaceContainerHighest,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (score != null) {
                drawArc(
                    color = activeColor,
                    startAngle = -90f,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = score?.toString() ?: "--",
                style = (if (showDenominator) MaterialTheme.typography.headlineMedium
                else MaterialTheme.typography.titleMedium).tabular(),
                fontWeight = FontWeight.Bold,
                color = GymColors.OnSurface,
                lineHeight = if (showDenominator) 22.sp else 18.sp
            )
            if (showDenominator) {
                Text(
                    text = "/ 100",
                    style = GymMono.XSmall,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun SkeletonAlignmentCard(
    snapshots: List<KeyframeSnapshot>,
    track: PoseTrack,
    fps: Double,
    snapIndex: Int,
    onSnapIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (snapshots.isEmpty()) return
    val safeIdx = snapIndex.coerceIn(0, snapshots.lastIndex)
    val snap = snapshots[safeIdx]
    val aspect = snap.bitmap.width.toFloat() / snap.bitmap.height.toFloat().coerceAtLeast(1f)
    val timestampSec = if (fps > 0.1) (snap.frameIndex / fps).coerceAtLeast(0.0) else 0.0
    val mm = (timestampSec / 60.0).toInt()
    val ss = timestampSec % 60.0
    val timeLabel = String.format(Locale.US, "%02d:%04.1f", mm, ss)

    GymCard(modifier = modifier, contentPadding = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Skeleton Alignment Scrubber",
                style = MaterialTheme.typography.labelLarge,
                color = GymColors.OnSurface
            )
            Text(
                text = "${snap.label} • $timeLabel",
                style = GymMono.XSmall,
                color = GymColors.Primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspect.coerceIn(0.45f, 1.8f))
                .background(GymColors.SurfaceContainerLowest)
        ) {
            Image(
                bitmap = snap.bitmap.asImageBitmap(),
                contentDescription = "Pose frame ${snap.label}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (track.size == 0) return@Canvas
                val t = snap.frameIndex.coerceIn(0, track.size - 1)
                val bmpW = snap.bitmap.width.toFloat().coerceAtLeast(1f)
                val bmpH = snap.bitmap.height.toFloat().coerceAtLeast(1f)
                val scale = min(size.width / bmpW, size.height / bmpH)
                val ox = (size.width - bmpW * scale) * 0.5f
                val oy = (size.height - bmpH * scale) * 0.5f
                val xs = track.x[t]
                val ys = track.y[t]
                for ((a, b) in SKELETON_BONES) {
                    if (xs[a].isFinite() && ys[a].isFinite() && xs[b].isFinite() && ys[b].isFinite()) {
                        drawLine(
                            color = GymColors.Primary,
                            start = Offset(ox + xs[a].toFloat() * scale, oy + ys[a].toFloat() * scale),
                            end = Offset(ox + xs[b].toFloat() * scale, oy + ys[b].toFloat() * scale),
                            strokeWidth = 5f,
                            cap = StrokeCap.Round
                        )
                    }
                }
                for (j in 0 until 17) {
                    if (xs[j].isFinite() && ys[j].isFinite()) {
                        val center = Offset(ox + xs[j].toFloat() * scale, oy + ys[j].toFloat() * scale)
                        drawCircle(color = GymColors.Success, radius = 6.5f, center = center)
                        drawCircle(
                            color = Color.White,
                            radius = 6.5f,
                            center = center,
                            style = Stroke(width = 2f)
                        )
                    }
                }
            }
        }
        if (snapshots.size > 1) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Slider(
                    value = safeIdx.toFloat(),
                    onValueChange = { onSnapIndexChange(it.toInt().coerceIn(0, snapshots.lastIndex)) },
                    valueRange = 0f..snapshots.lastIndex.toFloat(),
                    steps = (snapshots.size - 2).coerceAtLeast(0),
                    colors = SliderDefaults.colors(
                        thumbColor = GymColors.Primary,
                        activeTrackColor = GymColors.Primary,
                        inactiveTrackColor = GymColors.SurfaceContainerHighest
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    snapshots.forEachIndexed { i, s ->
                        val shortLabel = when {
                            s.label.contains("rep", ignoreCase = true) -> {
                                val num = Regex("\\d+").find(s.label)?.value
                                if (num != null) "R$num" else "K${i + 1}"
                            }
                            else -> "K${i + 1}"
                        }
                        val active = i == safeIdx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) GymColors.PrimaryContainer else Color.Transparent)
                                .clickable { onSnapIndexChange(i) }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = shortLabel,
                                style = GymMono.XSmall,
                                color = if (active) GymColors.Primary else GymColors.OnSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }
    }
}

enum class BannerTone { SUCCESS, WARNING, ERROR, NEUTRAL }

@Composable
fun StatusBanner(
    text: String,
    tone: BannerTone,
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector? = null
) {
    val (bg, border, content, titleColor) = when (tone) {
        BannerTone.SUCCESS -> Quad(
            GymColors.SuccessContainer,
            GymColors.Success,
            GymColors.OnSuccessContainer,
            GymColors.Success
        )
        BannerTone.WARNING -> Quad(
            GymColors.WarningContainer,
            GymColors.Warning,
            GymColors.OnWarningContainer,
            GymColors.Warning
        )
        BannerTone.ERROR -> Quad(
            GymColors.ErrorContainer,
            GymColors.Error,
            GymColors.OnErrorContainer,
            GymColors.Error
        )
        BannerTone.NEUTRAL -> Quad(
            GymColors.SurfaceContainerHigh,
            GymColors.OutlineVariant,
            GymColors.OnSurface,
            GymColors.Primary
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = if (title != null) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(19.dp).padding(top = if (title != null) 2.dp else 0.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (title != null) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = titleColor
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (title != null) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = content
            )
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
fun ActiveWorkoutDock(
    sessionName: String,
    elapsedMinutes: Int,
    restRemainingSec: Int?,
    onResume: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onResume),
        shape = RoundedCornerShape(14.dp),
        color = GymColors.PrimaryContainer,
        border = BorderStroke(1.dp, GymColors.Primary.copy(alpha = 0.65f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = GymIcons.Dumbbell,
                    contentDescription = null,
                    tint = GymColors.Primary,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = sessionName,
                        style = MaterialTheme.typography.labelLarge,
                        color = GymColors.OnPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${elapsedMinutes}m active • Tap to return",
                        style = GymMono.XSmall,
                        color = GymColors.OnPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
            if (restRemainingSec != null && restRemainingSec > 0) {
                val mm = restRemainingSec / 60
                val ss = restRemainingSec % 60
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(GymColors.Primary)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%d:%02d", mm, ss),
                        style = GymMono.Small.copy(fontWeight = FontWeight.Bold),
                        color = GymColors.OnPrimary
                    )
                }
            } else {
                Icon(
                    imageVector = GymIcons.ChevronRight,
                    contentDescription = "Return to workout",
                    tint = GymColors.Primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun GymBottomNavBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(GymColors.Surface)
    ) {
        HorizontalDivider(thickness = 1.dp, color = GymColors.OutlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(68.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppTab.entries.forEach { tab ->
                val active = tab == selectedTab
                val tint = if (active) GymColors.Primary else GymColors.OnSurfaceVariant
                val interaction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) { onSelectTab(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(28.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) GymColors.PrimaryContainer.copy(alpha = 0.65f)
                                else Color.Transparent
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = tint,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
