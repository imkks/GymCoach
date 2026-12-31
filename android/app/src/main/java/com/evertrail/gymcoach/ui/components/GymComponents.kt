package com.evertrail.gymcoach.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.ripple
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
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
import com.evertrail.gymcoach.ui.theme.GymTokens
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
    TODAY("Today", GymIcons.Calendar),
    HOME("Coach", GymIcons.Videocam),
    LIBRARY("Exercises", GymIcons.Dumbbell),
    TRAIN("Train", GymIcons.Dumbbell),
    PROGRESS("Progress", GymIcons.Chart),
    LIVE("Live", GymIcons.Videocam),
    CUSTOM("Custom", GymIcons.CustomTune),
    PROFILE("Profile", GymIcons.Profile)
}

/** Tabs shown in the bottom bar: exactly Train / Coach / Progress
 *  (final design). Profile is NOT a tab — it opens from the profile
 *  icon in the Train/Coach/Progress headers and shows with no tab
 *  selected. Today merged into Train and Exercises demoted to a
 *  library entry from Train/Coach, so TODAY, LIBRARY and PROFILE stay
 *  in the enum only for routability; LIVE/CUSTOM stay routable via
 *  Coach. */
val BOTTOM_BAR_TABS: List<AppTab> = listOf(
    AppTab.TRAIN, AppTab.HOME, AppTab.PROGRESS
)

/**
 * Profile entry for tab-root headers (Train/Coach/Progress): a quiet
 * 48dp icon button, no filled circle. Other slices: place this at the
 * top-right of the Coach/Progress headers and wire it to the
 * `onOpenProfile: () -> Unit` callback MainActivity passes in.
 */
@Composable
fun GymProfileHeaderButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(48.dp)
            .pressScale(interactionSource)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick
            )
            .semantics {
                role = Role.Button
                contentDescription = "Open profile and settings"
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = GymIcons.Profile,
            contentDescription = null,
            tint = GymColors.OnSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
    }
}

/**
 * Flat settings row (Profile groups): leading icon in a fixed-width
 * column so labels align down the group, title (+ optional subtitle),
 * optional trailing value, chevron. No card, no fill — hairline
 * dividers between rows are the caller's job, as on Profile today.
 *
 * [leadingIcon] renders 22dp in the muted icon tint; pass null only
 * for a row that genuinely has no glyph — the column is still
 * reserved so the group stays aligned. Suggested Profile mapping
 * with today's [GymIcons]: Body scan = BodyScan, Body metrics =
 * Ruler, Units = CustomTune, One-rep max calculator = Chart,
 * reminders/notifications = Calendar, API key = Key, privacy = Lock,
 * profile/account = Profile.
 */
@Composable
fun GymSettingsRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    subtitle: String? = null,
    trailingLabel: String? = null,
    mutedTitle: Boolean = false,
    showChevron: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = title }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Fixed icon column: 22dp glyph, labels start at the same x
        // on every row whether or not a glyph is present.
        Box(
            modifier = Modifier.width(34.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = GymTokens.Palette.Muted,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (mutedTitle) {
                    GymColors.OnSurfaceVariant
                } else {
                    GymColors.OnSurface
                }
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
        if (trailingLabel != null) {
            Text(
                text = trailingLabel,
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = GymColors.OnSurfaceVariant
            )
        }
        if (showChevron) {
            Icon(
                imageVector = GymIcons.ChevronRight,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

object ExerciseDisplayNames {
    fun labelFor(key: String): String = when (key) {
        "auto" -> "Auto-detect"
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
        else -> key.replace('_', ' ').replace('-', ' ').split(' ')
            .joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
    }
}

/** Borderless by default (surface tone + spacing separate sections).
 *  Pass [borderColor] only for a selected/active state or a true warning. */
@Composable
fun GymCard(
    modifier: Modifier = Modifier,
    containerColor: Color = GymColors.SurfaceContainer,
    borderColor: Color = Color.Transparent,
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
        border = if (borderColor == Color.Transparent) null else BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .heightIn(min = 56.dp)
            .pressScale(interactionSource),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = GymColors.SurfaceContainerHigh,
            disabledContentColor = GymColors.OnSurfaceVariant.copy(alpha = 0.5f)
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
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
    val interactionSource = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .heightIn(min = 52.dp)
            .pressScale(interactionSource),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = GymColors.SurfaceContainerHigh,
            contentColor = GymColors.OnSurface,
            disabledContainerColor = GymColors.SurfaceContainerLow,
            disabledContentColor = GymColors.OnSurfaceVariant.copy(alpha = 0.45f)
        ),
        border = BorderStroke(1.dp, Color.Transparent),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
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
    val targetBorder = if (selected && enabled) GymColors.Primary else Color.Transparent
    val animSpec = tween<Color>(
        GymTokens.Motion.FastMs,
        easing = GymTokens.Motion.EaseStandard
    )
    val bg by animateColorAsState(targetValue = targetBg, animationSpec = animSpec, label = "chipBg")
    val fg by animateColorAsState(targetValue = targetFg, animationSpec = animSpec, label = "chipFg")
    val border by animateColorAsState(targetValue = targetBorder, animationSpec = animSpec, label = "chipBorder")
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .pressScale(interactionSource)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp)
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
    size: Dp = 48.dp,
    containerColor: Color = GymColors.SurfaceContainerHigh,
    iconTint: Color = GymColors.OnSurface,
    borderColor: Color = Color.Transparent
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .pressScale(interactionSource)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, borderColor, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick
            ),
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
    score >= 85 -> GymColors.Success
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
    val reducedMotion = rememberReducedMotion()
    val animatedSweep by animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(
                durationMillis = GymTokens.Motion.ScoreMs,
                easing = GymTokens.Motion.EaseEnter
            )
        },
        label = "scoreSweep"
    )

    Box(
        modifier = modifier.size(size).clearAndSetSemantics {
            contentDescription =
                if (score == null) "Form score not measured"
                else "Form score $score of 100"
        },
        contentAlignment = Alignment.Center
    ) {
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
                text = "Replay",
                style = MaterialTheme.typography.labelLarge,
                color = GymColors.OnSurface
            )
            Text(
                text = "${snap.label} • $timeLabel",
                style = GymMono.XSmall,
                color = GymColors.OnSurfaceVariant,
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
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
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
                                .clip(RoundedCornerShape(8.dp))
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
            Spacer(Modifier.height(12.dp))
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
            GymColors.OnSurface
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(
                1.dp,
                if (tone == BannerTone.WARNING || tone == BannerTone.ERROR) border
                else Color.Transparent,
                RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = if (title != null) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(20.dp).padding(top = if (title != null) 2.dp else 0.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = titleColor
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (title != null) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = content
            )
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

/**
 * Bottom nav: exactly Train / Coach / Progress. [selectedTab] is
 * nullable — pass null on Profile (and other header-entered surfaces)
 * so no tab reads as selected. Selection is quiet per the final
 * design: a small volt-tinted pill behind the icon plus a volt
 * icon+label, never the loud solid volt circle from the Stitch mock.
 */
@Composable
fun GymBottomNavBar(
    selectedTab: AppTab?,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()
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
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BOTTOM_BAR_TABS.forEach { tab ->
                val active = tab == selectedTab
                // Quiet selection: volt icon + label with a small
                // volt-tinted pill behind the icon only. Inactive tabs
                // are muted neutrals. Volt is selection/action, never
                // a status color.
                val tint = if (active) GymColors.Primary else GymColors.OnSurfaceVariant
                val pillBg by animateColorAsState(
                    targetValue = if (active) {
                        GymColors.PrimaryContainer
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(
                        GymTokens.Motion.FastMs,
                        easing = GymTokens.Motion.EaseStandard
                    ),
                    label = "navPillBg"
                )
                // Icon pop on becoming selected: 1.0 -> 1.08 -> 1.0.
                // Skipped on first composition (prevActive starts at
                // the initial value) and under reduced motion.
                val iconScale = remember { Animatable(1f) }
                var prevActive by remember { mutableStateOf(active) }
                LaunchedEffect(active) {
                    if (active && !prevActive && !reducedMotion) {
                        iconScale.animateTo(
                            targetValue = 1.08f,
                            animationSpec = tween(
                                GymTokens.Motion.PressMs,
                                easing = GymTokens.Motion.EaseStandard
                            )
                        )
                        iconScale.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                GymTokens.Motion.FastMs,
                                easing = GymTokens.Motion.EaseEnter
                            )
                        )
                    }
                    prevActive = active
                }
                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pressScale(interaction)
                        .semantics {
                            role = Role.Tab
                            selected = active
                            contentDescription = tab.label
                        }
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) {
                            // Subtle tick only when actually switching
                            // tabs; re-tapping the current tab (e.g.
                            // Train reset) stays silent.
                            if (!active) {
                                haptics.performHapticFeedback(
                                    HapticFeedbackType.TextHandleMove
                                )
                            }
                            onSelectTab(tab)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(pillBg)
                                .padding(horizontal = 14.dp, vertical = 3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale.value
                                        scaleY = iconScale.value
                                    }
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = tint,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tracker-local icons (overflow / close / star / check) in the same
 * 24x24 stroke style as [GymIcons], kept here so list rows and headers
 * never render text glyphs as icons.
 */
object TrackerIcons {
    private fun strokeIcon(
        name: String,
        strokeWidth: Float = 2f,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block
        )
    }.build()

    private fun PathBuilder.starPath() {
        moveTo(12f, 3f)
        lineTo(14.7f, 8.6f)
        lineTo(20.8f, 9.3f)
        lineTo(16.2f, 13.5f)
        lineTo(17.6f, 19.5f)
        lineTo(12f, 16.3f)
        lineTo(6.4f, 19.5f)
        lineTo(7.8f, 13.5f)
        lineTo(3.2f, 9.3f)
        lineTo(9.3f, 8.6f)
        close()
    }

    val MoreVert: ImageVector by lazy {
        strokeIcon("MoreVert", strokeWidth = 3.5f) {
            moveTo(12f, 5f); lineTo(12f, 5.01f)
            moveTo(12f, 12f); lineTo(12f, 12.01f)
            moveTo(12f, 19f); lineTo(12f, 19.01f)
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            moveTo(6f, 6f); lineTo(18f, 18f)
            moveTo(18f, 6f); lineTo(6f, 18f)
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check", strokeWidth = 2.5f) {
            moveTo(4f, 12.5f); lineTo(9.5f, 18f); lineTo(20f, 6f)
        }
    }

    val Star: ImageVector by lazy {
        ImageVector.Builder(
            name = "Star",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black), stroke = null) { starPath() }
        }.build()
    }

    val StarOutline: ImageVector by lazy {
        strokeIcon("StarOutline") { starPath() }
    }
}

/** One action in a [GymOverflowButton] menu. */
data class GymMenuAction(
    val label: String,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val subtitle: String? = null
)

/**
 * 48dp overflow button + dropdown: the demoted home for secondary
 * actions (rename / duplicate / delete / discard) that used to sit at
 * primary altitude in headers.
 */
@Composable
fun GymOverflowButton(
    contentDescription: String,
    actions: List<GymMenuAction>,
    modifier: Modifier = Modifier,
    containerColor: Color = GymColors.SurfaceContainerHigh,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(containerColor)
                .clickable(enabled = enabled) { expanded = true }
                .semantics {
                    role = Role.Button
                    this.contentDescription = contentDescription
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = TrackerIcons.MoreVert,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = action.label,
                                color = if (action.destructive) {
                                    GymColors.Error
                                } else {
                                    GymColors.OnSurface
                                }
                            )
                            action.subtitle?.let { subtitle ->
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                        }
                    },
                    leadingIcon = action.icon?.let { icon ->
                        {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (action.destructive) {
                                    GymColors.Error
                                } else {
                                    GymColors.OnSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    enabled = action.enabled,
                    onClick = {
                        expanded = false
                        action.onClick()
                    }
                )
            }
        }
    }
}
