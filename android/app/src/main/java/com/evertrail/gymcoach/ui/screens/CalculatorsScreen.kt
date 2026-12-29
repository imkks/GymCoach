package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.gymcoach.domain.Calculators
import com.evertrail.gymcoach.ui.components.GymCard
import com.evertrail.gymcoach.ui.components.GymIconCircleButton
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPillChip
import com.evertrail.gymcoach.ui.components.SectionHeader
import com.evertrail.gymcoach.ui.components.StatBlock
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.GymTokens
import java.util.Locale

/** The calculator tools that ship in V1. */
enum class CalculatorTool(val label: String) {
    PLATES("Plates"),
    WARMUP("Warm-up"),
    ONE_RM("1RM")
}

/**
 * V1 calculators: plate loading and warm-up ramps as in-workout utilities,
 * plus the 1RM estimator demoted behind Profile.
 *
 * Body & nutrition and volume landmarks were cut from V1 (neither tracking
 * nor coaching, highest claim liability) — see the clutter-free UX
 * direction doc. Their domain functions were removed with the UI.
 *
 * Callers open a specific tool via [initialTool] and restrict the selector
 * via [allowedTools]: in-workout entry points pass
 * `setOf(PLATES, WARMUP)` (the default), Profile passes
 * `initialTool = ONE_RM, allowedTools = setOf(ONE_RM)`. The tool selector
 * only renders when more than one tool is allowed. The no-arg call stays
 * valid and opens Plates with the Plates/Warm-up selector.
 *
 * Inputs start empty — no prefilled example person or weight is ever
 * presented as the user's. [initialWeightKg] may seed the weight field
 * with a real value the caller already knows (e.g. the current set's
 * weight); results only appear once the inputs are complete. All math
 * lives in [Calculators] (domain).
 */
@Composable
fun CalculatorsScreen(
    modifier: Modifier = Modifier,
    initialTool: CalculatorTool = CalculatorTool.PLATES,
    allowedTools: Set<CalculatorTool> =
        setOf(CalculatorTool.PLATES, CalculatorTool.WARMUP),
    initialWeightKg: Double? = null,
    showHeader: Boolean = true,
    onBack: (() -> Unit)? = null
) {
    // Enum order is the display order; an empty allowed set or an
    // initialTool outside it falls back to the first allowed tool.
    val tools = CalculatorTool.entries.filter { it in allowedTools }
        .ifEmpty { listOf(CalculatorTool.PLATES) }
    val startTool = if (initialTool in tools) initialTool else tools.first()
    var selectedTool by rememberSaveable(initialTool, allowedTools) {
        mutableStateOf(startTool)
    }

    Box(modifier = modifier.fillMaxSize().background(GymColors.Background)) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GymTokens.Spacing.ScreenPadding)
            .padding(
                // Clear the fixed back button when present.
                top = if (onBack != null) 64.dp else GymTokens.Spacing.Xl,
                bottom = GymTokens.Spacing.Xxxl
            ),
        verticalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Lg)
    ) {
        if (showHeader) {
            Column(verticalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Xs)) {
                Text(
                    text = if (tools.size == 1) {
                        when (tools.first()) {
                            CalculatorTool.PLATES -> "Plate loader"
                            CalculatorTool.WARMUP -> "Warm-up sets"
                            CalculatorTool.ONE_RM -> "1RM estimator"
                        }
                    } else {
                        "Calculators"
                    },
                    style = MaterialTheme.typography.headlineLarge,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "Estimates to plan training — not medical advice",
                    style = bodyTextStyle(),
                    color = GymColors.OnSurfaceVariant
                )
            }
        }

        // Pills are reserved for this tool selector (and the small filter
        // rows inside each tool). One tool at a time; each section's
        // inputs are rememberSaveable, so switching away and back keeps
        // what was typed.
        if (tools.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Sm)
            ) {
                tools.forEach { tool ->
                    GymPillChip(
                        label = tool.label,
                        selected = tool == selectedTool,
                        onClick = { selectedTool = tool }
                    )
                }
            }
        }

        when (selectedTool) {
            CalculatorTool.PLATES -> PlateLoaderSection(initialWeightKg)
            CalculatorTool.WARMUP -> WarmupSection(initialWeightKg)
            CalculatorTool.ONE_RM -> OneRepMaxSection(initialWeightKg)
        }
    }
    if (onBack != null) {
        GymIconCircleButton(
            icon = GymIcons.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            size = 48.dp,
            containerColor = GymColors.Background,
            modifier = Modifier.statusBarsPadding().padding(start = 12.dp, top = 8.dp)
        )
    }
    }
}

/** Body text is 15sp primary; 13sp grey is caption-only. */
@Composable
private fun bodyTextStyle(): TextStyle =
    MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp)

// ---------------------------------------------------------------------------
// Plate loader
// ---------------------------------------------------------------------------

private val STANDARD_PLATES_KG = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)

@Composable
private fun PlateLoaderSection(initialWeightKg: Double?) {
    var targetText by rememberSaveable(initialWeightKg) {
        mutableStateOf(seedText(initialWeightKg))
    }
    var barChoice by rememberSaveable { mutableIntStateOf(0) } // 0=20, 1=15, 2=custom
    var customBarText by rememberSaveable { mutableStateOf("") }
    var showPerSide by rememberSaveable { mutableStateOf(false) }

    val targetKg = targetText.positiveDoubleOrNull()
    val barKg = when (barChoice) {
        0 -> 20.0
        1 -> 15.0
        else -> customBarText.positiveDoubleOrNull()
    }
    val loading = if (targetKg != null && barKg != null && targetKg >= barKg) {
        runCatching {
            Calculators.plateLoading(targetKg, barKg, STANDARD_PLATES_KG)
        }.getOrNull()
    } else null

    CalcSection(title = "Plate loader") {
        NumberField(
            label = "Target weight (kg)",
            value = targetText,
            onValueChange = { targetText = it },
            modifier = Modifier.fillMaxWidth()
        )
        ChipRow(
            label = "Bar",
            options = listOf("20 kg", "15 kg", "Custom"),
            selectedIndex = barChoice,
            onSelect = { barChoice = it }
        )
        if (barChoice == 2) {
            NumberField(
                label = "Custom bar weight (kg)",
                value = customBarText,
                onValueChange = { customBarText = it },
                modifier = Modifier.fillMaxWidth()
            )
        }

        when {
            targetKg == null ->
                HintText("Enter a target weight to see how to load the bar.")
            barKg == null ->
                HintText("Enter a custom bar weight above 0.")
            targetKg < barKg ->
                HintText("Target is below the bar weight — nothing to load.")
            loading == null ->
                HintText("Couldn't load that combination with standard plates.")
            else -> {
                ResultHero(
                    label = "Achieved",
                    value = fmt1(loading.achievedKg),
                    unit = "kg",
                    caption = if (loading.perSideKg.isEmpty()) {
                        "Bar only — nothing to load"
                    } else {
                        "${fmt1(targetKg)} kg = " +
                            loading.perSideKg.joinToString("+") { fmt1(it) } +
                            " per side"
                    }
                )
                if (loading.perSideKg.isNotEmpty()) {
                    PlateBarDiagram(perSideKg = loading.perSideKg, barKg = barKg)
                    ExpandRow("Per side", showPerSide) { showPerSide = !showPerSide }
                    if (showPerSide) {
                        // Group identical plates: 25, 25, 10 -> "25 kg ×2"
                        val grouped = loading.perSideKg.groupingBy { it }.eachCount()
                        CompactGrid(
                            cells = grouped.entries
                                .sortedByDescending { it.key }
                                .map { (plate, count) ->
                                    (if (count > 1) "×$count plates" else "1 plate") to
                                        "${fmt1(plate)} kg"
                                }
                        )
                    }
                }
                if (loading.remainderKg > 0.01) {
                    Text(
                        text = "${fmt1(loading.remainderKg)} kg short of target " +
                            "with standard plates.",
                        style = bodyTextStyle(),
                        color = GymColors.OnSurfaceVariant
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Warm-up generator
// ---------------------------------------------------------------------------

@Composable
private fun WarmupSection(initialWeightKg: Double?) {
    var workingText by rememberSaveable(initialWeightKg) {
        mutableStateOf(seedText(initialWeightKg))
    }
    var barChoice by rememberSaveable { mutableIntStateOf(0) } // 0=20, 1=15

    val workingKg = workingText.positiveDoubleOrNull()
    val barKg = if (barChoice == 0) 20.0 else 15.0
    val sets = if (workingKg != null && workingKg > barKg) {
        runCatching { Calculators.warmupSets(workingKg, barKg) }.getOrNull().orEmpty()
    } else emptyList()

    CalcSection(title = "Warm-up sets") {
        NumberField(
            label = "Working weight (kg)",
            value = workingText,
            onValueChange = { workingText = it },
            modifier = Modifier.fillMaxWidth()
        )
        ChipRow(
            label = "Bar",
            options = listOf("20 kg", "15 kg"),
            selectedIndex = barChoice,
            onSelect = { barChoice = it }
        )

        when {
            workingKg == null ->
                HintText("Enter your working weight to see the warm-up ramp.")
            workingKg <= barKg ->
                HintText("Working weight is at or below the bar — just warm up with the bar.")
            sets.isEmpty() -> HintText("No warm-up sets for that weight.")
            else -> {
                SubHeading("Ramp")
                val cells = sets.map { set ->
                    Triple(
                        fmtPercent(set.percent.toDouble()),
                        "${fmt1(set.weightKg)} kg × ${set.reps}",
                        false
                    )
                } + Triple(
                    "Top set",
                    "${fmt1(workingKg)} kg",
                    true
                )
                cells.chunked(3).forEach { rowCells ->
                    Row(horizontalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Sm)) {
                        rowCells.forEach { (caption, value, isTop) ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(GymTokens.Shape.Small)
                                    .background(
                                        if (isTop) {
                                            GymColors.Primary
                                        } else {
                                            GymColors.SurfaceContainerLow
                                        }
                                    )
                                    .padding(
                                        horizontal = GymTokens.Spacing.Md,
                                        vertical = GymTokens.Spacing.Sm
                                    ),
                                verticalArrangement =
                                    Arrangement.spacedBy(GymTokens.Spacing.Xs)
                            ) {
                                Text(
                                    text = caption,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isTop) {
                                        GymColors.OnPrimary
                                    } else {
                                        GymColors.OnSurfaceVariant
                                    },
                                    maxLines = 1
                                )
                                Text(
                                    text = value,
                                    style = GymMono.Medium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (isTop) {
                                        GymColors.OnPrimary
                                    } else {
                                        GymColors.OnSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        repeat(3 - rowCells.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// One-rep max (demoted: reached from Profile, not the workout)
// ---------------------------------------------------------------------------

@Composable
private fun OneRepMaxSection(initialWeightKg: Double?) {
    var weightText by rememberSaveable(initialWeightKg) {
        mutableStateOf(seedText(initialWeightKg))
    }
    var repsText by rememberSaveable { mutableStateOf("") }
    var useLb by rememberSaveable { mutableStateOf(false) }
    var showTables by rememberSaveable { mutableStateOf(false) }
    val unit = if (useLb) "lb" else "kg"

    val weightInput = weightText.positiveDoubleOrNull()
    val reps = repsText.toIntOrNull()?.takeIf { it in 1..30 }
    val weightKg = weightInput?.let { if (useLb) Calculators.lbToKg(it) else it }
    val estimate = if (weightKg != null && reps != null) {
        runCatching { Calculators.estimateOneRepMax(weightKg, reps) }.getOrNull()
    } else null

    fun display(kg: Double): String =
        fmt1(if (useLb) Calculators.kgToLb(kg) else kg) + " " + unit

    CalcSection(title = "1RM estimator") {
        ChipRow(
            label = "Unit",
            options = listOf("kg", "lb"),
            selectedIndex = if (useLb) 1 else 0,
            onSelect = { useLb = it == 1 }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Md)) {
            NumberField(
                label = "Weight ($unit)",
                value = weightText,
                onValueChange = { weightText = it },
                modifier = Modifier.weight(1f)
            )
            NumberField(
                label = "Reps",
                value = repsText,
                onValueChange = { repsText = it },
                decimal = false,
                modifier = Modifier.weight(1f)
            )
        }

        if (estimate == null) {
            HintText("Enter a weight above 0 and 1–30 reps to see your estimated 1RM.")
        } else {
            ResultHero(
                label = "Estimated 1RM",
                value = fmt1(
                    if (useLb) Calculators.kgToLb(estimate.averageKg)
                    else estimate.averageKg
                ),
                unit = unit,
                caption = "${display(weightKg ?: 0.0)} × $reps = e1RM"
            )
            Text(
                text = "Epley ${display(estimate.epleyKg)} · " +
                    "Brzycki ${display(estimate.brzyckiKg)} · " +
                    when (estimate.confidence) {
                        Calculators.Confidence.HIGH -> "High confidence"
                        Calculators.Confidence.MEDIUM -> "Medium confidence"
                        Calculators.Confidence.LOW -> "Low confidence"
                    },
                style = bodyTextStyle(),
                color = GymColors.OnSurfaceVariant
            )

            ExpandRow("Tables", showTables) { showTables = !showTables }
            if (showTables) {
                val percentRows = runCatching {
                    Calculators.percentTable(estimate.averageKg)
                }.getOrNull().orEmpty()
                if (percentRows.isNotEmpty()) {
                    SubHeading("% of 1RM")
                    CompactGrid(
                        cells = percentRows.map {
                            fmtPercent(it.percent.toDouble()) to display(it.weightKg)
                        }
                    )
                }
                val repRows = runCatching {
                    Calculators.repMaxTable(estimate.averageKg)
                }.getOrNull().orEmpty()
                if (repRows.isNotEmpty()) {
                    SubHeading("Rep-max estimates")
                    CompactGrid(
                        cells = repRows.map { "${it.reps}RM" to display(it.weightKg) }
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shared building blocks
// ---------------------------------------------------------------------------

@Composable
private fun CalcSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    GymCard {
        SectionHeader(title = title)
        content()
    }
}

/** Quiet expand/collapse row for secondary tables and grids. */
@Composable
private fun ExpandRow(label: String, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = GymTokens.Size.MinTouchTarget)
            .clickable(onClick = onToggle)
            .padding(vertical = GymTokens.Spacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = GymColors.OnSurface
        )
        Icon(
            imageVector = if (expanded) GymIcons.ChevronUp else GymIcons.ChevronDown,
            contentDescription = if (expanded) "Collapse $label" else "Expand $label",
            tint = GymColors.OnSurfaceVariant,
            modifier = Modifier.size(GymTokens.Size.IconMedium)
        )
    }
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    decimal: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            // Keep only digits and at most one decimal point.
            val filtered = raw.filter { it.isDigit() || (decimal && it == '.') }
            val cleaned = if (decimal && filtered.count { it == '.' } > 1) {
                val firstDot = filtered.indexOf('.')
                filtered.filterIndexed { i, c -> c != '.' || i == firstDot }
            } else filtered
            if (cleaned.length <= 7) onValueChange(cleaned)
        },
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number
        ),
        textStyle = GymMono.Medium.copy(
            color = GymColors.OnSurface,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        ),
        shape = GymTokens.Shape.Medium,
        colors = libraryTextFieldColors(),
        modifier = modifier.heightIn(min = 60.dp)
    )
}

@Composable
private fun ChipRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Sm)) {
        Text(
            text = label,
            style = bodyTextStyle(),
            color = GymColors.OnSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Sm)
        ) {
            options.forEachIndexed { index, option ->
                GymPillChip(
                    label = option,
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) }
                )
            }
        }
    }
}

@Composable
private fun SubHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = GymColors.OnSurface
    )
}

/**
 * Result-first hero: the one key figure per tool, in volt, with the
 * equation/context as a mono caption underneath. Nothing else on these
 * surfaces spends volt except the selected pill and the warm-up top set.
 */
@Composable
private fun ResultHero(
    label: String,
    value: String,
    unit: String?,
    caption: String? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(GymTokens.Shape.Large)
            .background(GymColors.SurfaceContainerLow)
            .padding(
                horizontal = GymTokens.Spacing.Lg,
                vertical = GymTokens.Spacing.Lg
            ),
        verticalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Xs)
    ) {
        StatBlock(
            label = label,
            value = value,
            unit = unit,
            accentColor = GymColors.Primary
        )
        if (!caption.isNullOrBlank()) {
            Text(
                text = caption,
                style = GymMono.Small,
                color = GymColors.OnSurfaceVariant
            )
        }
    }
}

/**
 * Visual barbell for the plate loader: neutral plates mirrored around the
 * bar, tallest (heaviest) innermost. Decorative — the per-side equation
 * and grid carry the same information for screen readers via the
 * container description.
 */
@Composable
private fun PlateBarDiagram(perSideKg: List<Double>, barKg: Double) {
    val description = "Barbell diagram: ${fmt1(barKg)} kilogram bar with " +
        perSideKg.joinToString(", ") { "${fmt1(it)} kilogram" } +
        " plates per side"
    val plateWidth = if (perSideKg.size > 5) 16.dp else 24.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(GymTokens.Shape.Large)
            .background(GymColors.SurfaceContainerLowest)
            .padding(
                horizontal = GymTokens.Spacing.Md,
                vertical = GymTokens.Spacing.Lg
            )
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        // Left side reads lightest-outermost, like a real loaded bar.
        perSideKg.reversed().forEach { plate ->
            PlateBlock(plateKg = plate, width = plateWidth)
            Spacer(Modifier.width(GymTokens.Spacing.Xs))
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(GymTokens.Spacing.Md)
                .clip(GymTokens.Shape.Small)
                .background(GymColors.SurfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = fmt1(barKg),
                style = GymMono.XSmall,
                color = GymColors.OnSurfaceVariant,
                maxLines = 1
            )
        }
        perSideKg.forEach { plate ->
            Spacer(Modifier.width(GymTokens.Spacing.Xs))
            PlateBlock(plateKg = plate, width = plateWidth)
        }
    }
}

@Composable
private fun PlateBlock(plateKg: Double, width: androidx.compose.ui.unit.Dp) {
    val height = when {
        plateKg >= 20.0 -> 84.dp
        plateKg >= 15.0 -> 72.dp
        plateKg >= 10.0 -> 60.dp
        plateKg >= 5.0 -> 48.dp
        else -> 36.dp
    }
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(GymTokens.Shape.Small)
            .background(GymColors.SurfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = fmt1(plateKg),
            style = GymMono.XSmall.copy(fontWeight = FontWeight.Bold),
            color = GymColors.OnSurface,
            maxLines = 1
        )
    }
}

/** Compact two-column grid of caption + mono-value cells. */
@Composable
private fun CompactGrid(cells: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Sm)) {
        cells.chunked(2).forEach { rowCells ->
            Row(horizontalArrangement = Arrangement.spacedBy(GymTokens.Spacing.Md)) {
                rowCells.forEach { (caption, value) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(GymTokens.Shape.Small)
                            .background(GymColors.SurfaceContainerLow)
                            .padding(
                                horizontal = GymTokens.Spacing.Md,
                                vertical = GymTokens.Spacing.Sm
                            ),
                        verticalArrangement =
                            Arrangement.spacedBy(GymTokens.Spacing.Xs)
                    ) {
                        Text(
                            text = caption,
                            style = MaterialTheme.typography.bodySmall,
                            color = GymColors.OnSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = value,
                            style = GymMono.Medium.copy(fontWeight = FontWeight.Bold),
                            color = GymColors.OnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (rowCells.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HintText(text: String) {
    Text(
        text = text,
        style = bodyTextStyle(),
        color = GymColors.OnSurfaceVariant
    )
}

// ---------------------------------------------------------------------------
// Formatting / parsing helpers
// ---------------------------------------------------------------------------

private fun String.positiveDoubleOrNull(): Double? =
    toDoubleOrNull()?.takeIf { it > 0.0 && it.isFinite() }

/**
 * Text for a caller-supplied real weight, or empty when there is none.
 * Never invents a value: invalid seeds render as an empty field.
 */
private fun seedText(weightKg: Double?): String =
    if (weightKg != null && weightKg.isFinite() && weightKg > 0.0) {
        if (weightKg % 1.0 == 0.0) weightKg.toInt().toString() else fmt1(weightKg)
    } else ""

private fun fmt1(value: Double): String = String.format(Locale.US, "%.1f", value)

/** Accepts either a fraction (0.85) or a whole percent (85). */
private fun fmtPercent(value: Double): String {
    val pct = if (value in 0.0..1.0) value * 100.0 else value
    return if (pct % 1.0 == 0.0) "${pct.toInt()}%" else fmt1(pct) + "%"
}
