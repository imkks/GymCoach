package com.evertrail.gymcoach.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.profile.BodySegment
import com.evertrail.gymcoach.ui.components.BannerTone
import com.evertrail.gymcoach.ui.components.GymGroupedCard
import com.evertrail.gymcoach.ui.components.GymIconChip
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymMenuAction
import com.evertrail.gymcoach.ui.components.GymOverflowButton
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.components.SectionHeader
import com.evertrail.gymcoach.ui.components.StatusBanner
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.tabular
import java.util.Locale

/**
 * Body scan setup (clutter-free final): fixed header, silhouette
 * framing guide in a grouped card, height first and prominent in
 * its own card, quiet mode segmented control, privacy card, and a
 * sticky thumb-zone footer — volt
 * "Start scan" plus a quiet "Upload a video instead". The setup fits
 * without scrolling on a typical phone; saved measurements, clip
 * import and explanations sit below in the same scroll region so
 * nothing is clipped on short screens or at large font scales.
 *
 * Honesty rules preserved: ratios are measured from the scan, cm
 * values are scaled by the entered height, assumed segments and
 * warnings are named, and the quality score is shown as recorded.
 */
@Composable
fun BodyScanScreen(
    bodyProfile: BodyProfile?,
    heightText: String,
    splitScanMode: Boolean,
    scanFullUri: Uri?,
    scanUpperUri: Uri?,
    scanLowerUri: Uri?,
    scanRunning: Boolean,
    scanStatus: String,
    onHeightChange: (String) -> Unit,
    onModeChange: (Boolean) -> Unit,
    onStartLiveScan: () -> Unit,
    onPickFullClip: () -> Unit,
    onPickUpperClip: () -> Unit,
    onPickLowerClip: () -> Unit,
    onRunScanFromClips: () -> Unit,
    onClearProfile: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canRunFromClips = if (!splitScanMode) {
        scanFullUri != null
    } else {
        scanUpperUri != null && scanLowerUri != null
    }
    var showClipPicker by remember { mutableStateOf(false) }
    var showWhy by remember { mutableStateOf(false) }

    LaunchedEffect(scanFullUri, scanUpperUri, scanLowerUri, scanRunning) {
        if (scanFullUri != null || scanUpperUri != null ||
            scanLowerUri != null || scanRunning
        ) {
            showClipPicker = true
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
    ) {
        // Fixed header: back, centered title, overflow for demoted actions.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(GymTokens.Size.MinTouchTarget)
                    .clip(CircleShape)
                    .clickable(onClick = onBack)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Back"
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GymIcons.ArrowBack,
                    contentDescription = null,
                    tint = GymColors.OnSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = "Body scan",
                style = MaterialTheme.typography.titleLarge,
                color = GymColors.OnSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            GymOverflowButton(
                contentDescription = "Body scan options",
                containerColor = GymColors.Background,
                actions = buildList {
                    add(
                        GymMenuAction(
                            label = "Why we ask",
                            subtitle = if (showWhy) "Shown below" else null,
                            onClick = { showWhy = !showWhy }
                        )
                    )
                    add(
                        GymMenuAction(
                            label = "Skip for now",
                            enabled = !scanRunning,
                            onClick = onBack
                        )
                    )
                    if (bodyProfile != null) {
                        add(
                            GymMenuAction(
                                label = "Clear body profile",
                                destructive = true,
                                enabled = !scanRunning,
                                onClick = onClearProfile
                            )
                        )
                    }
                }
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GymTokens.Spacing.ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Silhouette framing guide, grouped card.
            GymGroupedCard {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BodyScanSilhouetteCanvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(252.dp)
                        .semantics {
                            contentDescription = "Framing guide: stand inside the " +
                                "corner marks, whole body in frame, arms relaxed."
                        }
                )
                Text(
                    text = if (splitScanMode) {
                        "Upper clip: head to hips. Lower clip: hips to ankles. " +
                            "Arms relaxed."
                    } else {
                        "Face front, then turn side-on. Whole body in frame, " +
                            "arms relaxed."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymColors.OnSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    StanceStep(
                        step = "Step 1",
                        title = if (splitScanMode) "Upper body" else "Face front",
                        subtitle = if (splitScanMode) {
                            "Head to hips, about 2 seconds"
                        } else {
                            "Arms relaxed at sides, about 2 seconds"
                        },
                        modifier = Modifier.weight(1f)
                    )
                    StanceStep(
                        step = "Step 2",
                        title = if (splitScanMode) "Lower body" else "Turn side-on",
                        subtitle = if (splitScanMode) {
                            "Hips to ankles, about 2 seconds"
                        } else {
                            "Neutral standing profile, about 2 seconds"
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            }

            // Height first and prominent: the scan needs it before
            // anything else, and it scales every cm value.
            GymGroupedCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Height",
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant
                )
                OutlinedTextField(
                    value = heightText,
                    onValueChange = onHeightChange,
                    suffix = {
                        Text(
                            text = "cm",
                            style = MaterialTheme.typography.bodyLarge,
                            color = GymColors.OnSurfaceVariant
                        )
                    },
                    supportingText = {
                        Text(
                            text = "Height calibrates your proportions for form " +
                                "checks. Ratios are measured from your scan; cm " +
                                "values are scaled by the height you enter."
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.displayMedium.tabular()
                        .copy(color = GymColors.OnSurface),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GymColors.Outline,
                        unfocusedBorderColor = GymColors.Hairline,
                        focusedContainerColor = GymColors.Background,
                        unfocusedContainerColor = GymColors.Background,
                        cursorColor = GymColors.OnSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                )
            }
            }

            // Mode: quiet neutral segmented control, no volt.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(GymColors.SurfaceContainer)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val modes = listOf(false to "Full body", true to "Small-room split")
                modes.forEach { (isSplit, label) ->
                    val selected = splitScanMode == isSplit
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = GymTokens.Size.MinTouchTarget)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) {
                                    GymColors.Raised
                                } else {
                                    GymColors.SurfaceContainer
                                }
                            )
                            .clickable(enabled = !scanRunning) { onModeChange(isSplit) }
                            .semantics {
                                role = Role.Tab
                                this.selected = selected
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) {
                                GymColors.OnSurface
                            } else {
                                GymColors.OnSurfaceVariant
                            },
                            maxLines = 1
                        )
                    }
                }
            }

            // Privacy, grouped card with a lock chip.
            GymGroupedCard {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GymIconChip(icon = GymIcons.Lock)
                    Text(
                        text = "Scan runs on-device. Ratios are measured from your " +
                            "scan and stored only — no photos or videos saved, " +
                            "never uploaded. Delete anytime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Measurements only once a profile exists. Flat rows,
            // quality score and assumed segments named as recorded.
            if (bodyProfile != null) {
                GymGroupedCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GymIconChip(icon = GymIcons.Ruler)
                        SectionHeader(
                            title = "Measurements detected",
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Calibrated",
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                    FlatMeasureRow(
                        label = "Height",
                        value = String.format(
                            Locale.US,
                            "%.0f cm",
                            bodyProfile.heightCm
                        )
                    )
                    HorizontalDivider(color = GymColors.Hairline)
                    FlatMeasureRow(
                        label = "Femur / torso ratio",
                        value = String.format(Locale.US, "%.2f", bodyProfile.thighToTorso)
                    )
                    Text(
                        text = if (bodyProfile.qualityScore.isFinite()) {
                            "Scan quality: ${bodyProfile.qualityLabel} " +
                                "(${bodyProfile.qualityScore.toInt()}/100) · " +
                                "${bodyProfile.measuredCount}/${BodySegment.ALL.size} " +
                                "segments measured from scan"
                        } else {
                            "Saved before scan-quality tracking; rescan to see " +
                                "measured vs estimated segments."
                        },
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = GymColors.OnSurfaceVariant
                    )
                    if (bodyProfile.assumedSegments.isNotEmpty()) {
                        Text(
                            text = "Estimated from average (not measured): " +
                                bodyProfile.assumedSegments.joinToString(", ") {
                                    BodySegment.label(it)
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant
                        )
                    }
                    bodyProfile.warnings
                        .filterNot { it.startsWith("Estimated from average") }
                        .forEach { warning ->
                            StatusBanner(
                                text = warning,
                                tone = BannerTone.WARNING,
                                icon = GymIcons.CustomTune
                            )
                        }
                    StatusBanner(
                        text = "Segment lengths calibrate squat depth and hinge " +
                            "angles to your proportions. Squat & Lunge thresholds " +
                            "calibrated.",
                        tone = BannerTone.NEUTRAL,
                        icon = GymIcons.CustomTune
                    )
                }
                }
            }

            // Why we ask (expandable), grouped card.
            GymGroupedCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showWhy = !showWhy }
                        .semantics {
                            role = Role.Button
                            contentDescription = if (showWhy) {
                                "Hide why we ask"
                            } else {
                                "Show why we ask"
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GymIconChip(icon = GymIcons.Verified)
                    Text(
                        text = "Why we ask",
                        style = MaterialTheme.typography.bodyLarge,
                        color = GymColors.OnSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (showWhy) {
                            GymIcons.ChevronUp
                        } else {
                            GymIcons.ChevronDown
                        },
                        contentDescription = null,
                        tint = GymColors.OnSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                AnimatedVisibility(
                    visible = showWhy,
                    enter = fadeIn(
                        tween(GymMotion.SURFACE_ENTER_MS)
                    ) + expandVertically(),
                    exit = fadeOut(
                        tween(GymMotion.SURFACE_EXIT_MS)
                    ) + shrinkVertically()
                ) {
                    Text(
                        text = "Femur and torso proportions change what good depth " +
                            "and hinge angles look like for your body. Calibrating " +
                            "once keeps form thresholds honest for your build — " +
                            "no weight or body-fat judgement.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier.padding(
                            start = 16.dp, end = 16.dp, bottom = 16.dp
                        )
                    )
                }
            }

            // Gallery clip import, grouped card.
            AnimatedVisibility(
                visible = showClipPicker,
                enter = fadeIn(
                    tween(GymMotion.SURFACE_ENTER_MS)
                ) + expandVertically(),
                exit = fadeOut(
                    tween(GymMotion.SURFACE_EXIT_MS)
                ) + shrinkVertically()
            ) {
                GymGroupedCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GymIconChip(icon = GymIcons.VideoLibrary)
                        SectionHeader(title = "Import from gallery")
                    }
                    if (!splitScanMode) {
                        GymSecondaryButton(
                            text = if (scanFullUri == null) {
                                "Choose full-body clip"
                            } else {
                                "Full-body clip selected"
                            },
                            icon = if (scanFullUri == null) {
                                GymIcons.VideoLibrary
                            } else {
                                GymIcons.CheckCircle
                            },
                            onClick = onPickFullClip,
                            enabled = !scanRunning,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            GymSecondaryButton(
                                text = if (scanUpperUri == null) {
                                    "Upper clip"
                                } else {
                                    "Upper selected"
                                },
                                onClick = onPickUpperClip,
                                enabled = !scanRunning,
                                modifier = Modifier.weight(1f)
                            )
                            GymSecondaryButton(
                                text = if (scanLowerUri == null) {
                                    "Lower clip"
                                } else {
                                    "Lower selected"
                                },
                                onClick = onPickLowerClip,
                                enabled = !scanRunning,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (canRunFromClips) {
                        GymPrimaryButton(
                            text = if (scanRunning) "Scanning…" else "Run scan from clip",
                            onClick = onRunScanFromClips,
                            enabled = !scanRunning,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(
                    onClick = onBack,
                    enabled = !scanRunning,
                    modifier = Modifier.heightIn(min = GymTokens.Size.MinTouchTarget)
                ) {
                    Text(
                        text = "Skip for now",
                        style = MaterialTheme.typography.labelLarge,
                        color = GymColors.OnSurfaceVariant
                    )
                }
                if (bodyProfile != null) {
                    TextButton(
                        onClick = onClearProfile,
                        enabled = !scanRunning,
                        modifier = Modifier.heightIn(min = GymTokens.Size.MinTouchTarget)
                    ) {
                        Text(
                            text = "Clear body profile",
                            style = MaterialTheme.typography.labelLarge,
                            color = GymColors.OnErrorContainer
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Sticky thumb-zone footer: one volt primary, one quiet alternative.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(GymColors.Background)
                .navigationBarsPadding()
                .padding(
                    horizontal = GymTokens.Spacing.ScreenPadding,
                    vertical = 12.dp
                ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (scanRunning) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = GymColors.Primary,
                    trackColor = GymColors.Raised
                )
                Spacer(Modifier.height(8.dp))
            }
            if (scanStatus.isNotBlank()) {
                Text(
                    text = scanStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = GymColors.OnSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
            }
            GymPrimaryButton(
                text = "Start scan",
                icon = GymIcons.BodyScan,
                onClick = onStartLiveScan,
                enabled = !scanRunning,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
            )
            TextButton(
                onClick = {
                    if (!splitScanMode) {
                        showClipPicker = true
                        onPickFullClip()
                    } else {
                        showClipPicker = !showClipPicker
                    }
                },
                enabled = !scanRunning,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = GymTokens.Size.MinTouchTarget)
            ) {
                Text(
                    text = "Upload a video instead",
                    style = MaterialTheme.typography.labelLarge,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StanceStep(
    step: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = step,
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = GymColors.OnSurface
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
    }
}

@Composable
private fun FlatMeasureRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge.tabular()
                .copy(fontWeight = FontWeight.Medium),
            color = GymColors.OnSurface,
            maxLines = 1
        )
    }
}

/**
 * Side-on silhouette inside muted corner brackets with a dashed
 * ground line — the framing guide from the final design. Neutral
 * strokes only; volt is reserved for the Start scan action.
 */
@Composable
private fun BodyScanSilhouetteCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val bracket = GymColors.Muted.copy(alpha = 0.7f)
        val insetX = size.width * 0.16f
        val insetY = size.height * 0.04f
        val len = 22.dp.toPx()
        val stroke = 2.dp.toPx()
        // Corner brackets.
        drawLine(bracket, Offset(insetX, insetY), Offset(insetX + len, insetY), stroke, StrokeCap.Round)
        drawLine(bracket, Offset(insetX, insetY), Offset(insetX, insetY + len), stroke, StrokeCap.Round)
        drawLine(bracket, Offset(size.width - insetX, insetY), Offset(size.width - insetX - len, insetY), stroke, StrokeCap.Round)
        drawLine(bracket, Offset(size.width - insetX, insetY), Offset(size.width - insetX, insetY + len), stroke, StrokeCap.Round)
        drawLine(bracket, Offset(insetX, size.height - insetY), Offset(insetX + len, size.height - insetY), stroke, StrokeCap.Round)
        drawLine(bracket, Offset(insetX, size.height - insetY), Offset(insetX, size.height - insetY - len), stroke, StrokeCap.Round)
        drawLine(bracket, Offset(size.width - insetX, size.height - insetY), Offset(size.width - insetX - len, size.height - insetY), stroke, StrokeCap.Round)
        drawLine(bracket, Offset(size.width - insetX, size.height - insetY), Offset(size.width - insetX, size.height - insetY - len), stroke, StrokeCap.Round)

        val cx = size.width / 2f
        val groundY = size.height * 0.94f
        val headR = size.height * 0.075f
        val headCy = size.height * 0.16f
        val neckY = headCy + headR
        val shoulderY = neckY + size.height * 0.03f
        val hipY = size.height * 0.52f
        val kneeY = size.height * 0.73f
        val ankleY = groundY - size.height * 0.015f
        val halfTorso = size.width * 0.045f

        // Dashed ground line.
        drawLine(
            color = GymColors.Muted.copy(alpha = 0.6f),
            start = Offset(cx - size.width * 0.18f, groundY),
            end = Offset(cx + size.width * 0.18f, groundY),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 7f), 0f)
        )

        val outline = GymColors.OnSurfaceVariant
        val outlineStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)

        // Head.
        drawCircle(
            color = outline,
            radius = headR,
            center = Offset(cx, headCy),
            style = outlineStroke
        )

        // Side profile: back line down to the heel, front line down
        // to the toes, joined at the foot.
        val body = Path().apply {
            moveTo(cx - halfTorso * 0.5f, neckY)
            cubicTo(
                cx - halfTorso, shoulderY,
                cx - halfTorso, hipY - size.height * 0.10f,
                cx - halfTorso * 0.8f, hipY
            )
            cubicTo(
                cx - halfTorso * 0.7f, kneeY,
                cx - halfTorso * 0.6f, ankleY - size.height * 0.06f,
                cx - halfTorso * 0.5f, ankleY
            )
            lineTo(cx + halfTorso * 1.5f, ankleY)
            cubicTo(
                cx + halfTorso * 0.7f, ankleY - size.height * 0.04f,
                cx + halfTorso * 0.6f, kneeY,
                cx + halfTorso * 0.7f, hipY
            )
            cubicTo(
                cx + halfTorso, hipY - size.height * 0.12f,
                cx + halfTorso, shoulderY + size.height * 0.04f,
                cx + halfTorso * 0.5f, neckY
            )
        }
        drawPath(path = body, color = outline, style = outlineStroke)

        // Relaxed arm along the torso.
        val arm = Path().apply {
            moveTo(cx, shoulderY + size.height * 0.02f)
            cubicTo(
                cx - halfTorso * 0.2f, hipY - size.height * 0.14f,
                cx - halfTorso * 0.1f, hipY - size.height * 0.05f,
                cx, hipY + size.height * 0.02f
            )
        }
        drawPath(path = arm, color = outline, style = outlineStroke)
    }
}
