package com.evertrail.gymcoach.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evertrail.gymcoach.data.EquipmentAccess
import com.evertrail.gymcoach.data.ExperienceLevel
import com.evertrail.gymcoach.data.RoutineTemplates
import com.evertrail.gymcoach.data.TrainingGoal
import com.evertrail.gymcoach.data.UnitSystem
import com.evertrail.gymcoach.feature.onboarding.OnboardingLogic
import com.evertrail.gymcoach.feature.onboarding.OnboardingResult
import com.evertrail.gymcoach.feature.onboarding.OnboardingStep
import com.evertrail.gymcoach.feature.onboarding.OnboardingUiState
import com.evertrail.gymcoach.feature.onboarding.OnboardingViewModel
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.components.TelemetryLabel
import com.evertrail.gymcoach.ui.theme.GymTokens
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import com.evertrail.gymcoach.ui.theme.tabular
import java.util.Locale

/**
 * First-launch onboarding (Batch 6): welcome → goal → experience →
 * equipment → units → optional bodyweight/height → first routine →
 * camera-permission priming. Self-contained: step state lives in
 * [OnboardingViewModel], which persists through SettingsRepository
 * (including `onboardingCompleted`) before either callback fires.
 *
 * Coordinator wiring (MainActivity): collect
 * `SettingsRepository(context).onboardingCompleted` (or
 * `viewModel.settings` from GymCoachViewModel); while it is false, show
 * this screen instead of the tab host. [onFinish] receives the validated
 * picks (e.g. to deep-link into the chosen routine); [onSkip] means the
 * user bailed — partial picks were still persisted. Either way the
 * settings flow flipping to completed=true is what dismisses the flow.
 *
 * The camera step only primes: it never requests permission itself.
 * Pass [onRequestCamera] to show an "Enable camera" button that hands
 * the actual permission request to MainActivity; null hides the button
 * and the step is explanation-only.
 */
@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    onFinish: (OnboardingResult) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestCamera: (() -> Unit)? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    var callbackFired by remember { mutableStateOf(false) }
    LaunchedEffect(state.completedResult) {
        val result = state.completedResult
        if (result != null && !callbackFired) {
            callbackFired = true
            if (state.completedViaSkip) onSkip() else onFinish(result)
        }
    }

    BackHandler(enabled = state.step != OnboardingStep.first) {
        viewModel.goBack()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding()
    ) {
        OnboardingHeader(
            state = state,
            onBack = { viewModel.goBack() },
            onSkip = { viewModel.skip() }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            when (state.step) {
                OnboardingStep.WELCOME -> WelcomeStep()
                OnboardingStep.GOAL -> GoalStep(state, viewModel)
                OnboardingStep.EXPERIENCE -> ExperienceStep(state, viewModel)
                OnboardingStep.EQUIPMENT -> EquipmentStep(state, viewModel)
                OnboardingStep.UNITS -> UnitsStep(state, viewModel)
                OnboardingStep.BODY -> BodyStep(state, viewModel)
                OnboardingStep.ROUTINE -> RoutineStep(state, viewModel)
                OnboardingStep.CAMERA -> CameraStep(onRequestCamera)
            }
            Spacer(Modifier.height(24.dp))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            TelemetryLabel(
                text = "Step ${state.step.number} / ${OnboardingStep.total}",
                modifier = Modifier.padding(bottom = 8.dp)
            )
            GymPrimaryButton(
                text = when {
                    state.isSaving -> "Saving…"
                    state.step == OnboardingStep.WELCOME -> "Get started"
                    state.isLastStep -> "Start training"
                    else -> "Continue"
                },
                onClick = { viewModel.continueFlow() },
                enabled = state.canContinue && !state.isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
            )
        }
    }
}

@Composable
private fun OnboardingHeader(
    state: OnboardingUiState,
    onBack: () -> Unit,
    onSkip: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.step != OnboardingStep.first) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = GymIcons.ArrowBack,
                        contentDescription = "Back",
                        tint = GymColors.OnSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                Spacer(Modifier.size(48.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                TelemetryLabel(text = "GymCoach", color = GymTokens.Palette.Volt)
                Text(
                    text = String.format(
                        Locale.US,
                        "Step %d of %d",
                        state.step.number,
                        OnboardingStep.total
                    ),
                    style = GymMono.Small,
                    color = GymColors.OnSurfaceVariant
                )
            }
            TextButton(
                onClick = onSkip,
                enabled = !state.isSaving,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = "Skip",
                    style = MaterialTheme.typography.labelLarge,
                    color = GymColors.OnSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OnboardingStep.entries.forEach { step ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (step.ordinal <= state.step.ordinal) {
                                GymColors.Primary
                            } else {
                                GymColors.SurfaceContainerHighest
                            }
                        )
                )
            }
        }
    }
}

@Composable
private fun StepTitle(eyebrow: String, title: String, subtitle: String? = null) {
    Spacer(Modifier.height(16.dp))
    TelemetryLabel(text = eyebrow, color = GymTokens.Palette.Volt)
    Spacer(Modifier.height(8.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.displayMedium,
        color = GymColors.OnSurface
    )
    if (subtitle != null) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = GymColors.OnSurfaceVariant
        )
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun WelcomeStep() {
    Spacer(Modifier.height(24.dp))
    TelemetryLabel(text = "Welcome", color = GymTokens.Palette.Volt)
    Spacer(Modifier.height(12.dp))
    Text(
        text = "Train heavier.\nMove better.",
        style = MaterialTheme.typography.displayLarge.copy(
            fontSize = MaterialTheme.typography.displayLarge.fontSize * 1.35f,
            lineHeight = MaterialTheme.typography.displayLarge.lineHeight * 1.35f
        ),
        color = GymColors.OnSurface
    )
    Spacer(Modifier.height(16.dp))
    Text(
        text = "Log every set, check your form on-device, and let the " +
            "numbers — not guesswork — drive your next session. One question at a time.",
        style = MaterialTheme.typography.bodyMedium,
        color = GymColors.OnSurfaceVariant
    )
    Spacer(Modifier.height(32.dp))
    ValueProp(
        icon = GymIcons.Videocam,
        label = "FORM CHECK",
        body = "Camera pose tracking scores every rep. Video never leaves your phone."
    )
    ValueProp(
        icon = GymIcons.Bolt,
        label = "FAST LOGGING",
        body = "Sets, reps, RPE and rest timers built for one thumb between sets."
    )
    ValueProp(
        icon = GymIcons.Chart,
        label = "REAL PROGRESS",
        body = "PRs, volume and bodyweight trends from your own training history."
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = "Eight quick steps. Skip anything — you can change it all later.",
        style = GymMono.XSmall,
        color = GymColors.OnSurfaceVariant
    )
}

@Composable
private fun ValueProp(icon: ImageVector, label: String, body: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(GymColors.SurfaceContainer)
            .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(GymColors.SurfaceContainerHigh)
                .border(1.dp, GymColors.OutlineVariant, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = GymColors.Primary,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(Modifier.size(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            TelemetryLabel(text = label)
            Spacer(Modifier.height(3.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }
    }
}

@Composable
private fun ChoiceCard(
    title: String,
    body: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) GymColors.PrimaryContainer
                else GymColors.SurfaceContainer
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) GymColors.Primary
                else GymColors.OutlineVariant,
                shape = RoundedCornerShape(16.dp)
            )
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                if (badge != null) {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = badge,
                        style = GymMono.XSmall,
                        color = GymColors.OnPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(GymColors.Primary)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }
        if (selected) {
            Spacer(Modifier.size(12.dp))
            Icon(
                imageVector = GymIcons.CheckCircle,
                contentDescription = "Selected",
                tint = GymColors.Primary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun ChoiceList(content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
}

@Composable
private fun GoalStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    StepTitle(
        eyebrow = "YOUR GOAL",
        title = "What are you training for?",
        subtitle = "This tunes progression suggestions and what we surface first."
    )
    ChoiceList {
        ChoiceCard(
            title = "Strength",
            body = "Heavier squats, bench and deadlifts. Low reps, long rests.",
            selected = state.draft.goal == TrainingGoal.STRENGTH,
            onClick = { viewModel.selectGoal(TrainingGoal.STRENGTH) }
        )
        ChoiceCard(
            title = "Build muscle",
            body = "Hypertrophy volume across every muscle group.",
            selected = state.draft.goal == TrainingGoal.MUSCLE,
            onClick = { viewModel.selectGoal(TrainingGoal.MUSCLE) }
        )
        ChoiceCard(
            title = "Lose fat",
            body = "Keep muscle and performance while bodyweight trends down.",
            selected = state.draft.goal == TrainingGoal.FAT_LOSS,
            onClick = { viewModel.selectGoal(TrainingGoal.FAT_LOSS) }
        )
        ChoiceCard(
            title = "General fitness",
            body = "A bit of everything: strong, fit and consistent.",
            selected = state.draft.goal == TrainingGoal.GENERAL,
            onClick = { viewModel.selectGoal(TrainingGoal.GENERAL) }
        )
    }
}

@Composable
private fun ExperienceStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    StepTitle(
        eyebrow = "EXPERIENCE",
        title = "How long have you been lifting?",
        subtitle = "Honest answers get better starting weights and routines."
    )
    ChoiceList {
        ChoiceCard(
            title = "Beginner",
            body = "Under a year, or getting back into it after a break.",
            selected = state.draft.experience == ExperienceLevel.BEGINNER,
            onClick = { viewModel.selectExperience(ExperienceLevel.BEGINNER) }
        )
        ChoiceCard(
            title = "Intermediate",
            body = "1–3 years of consistent training.",
            selected = state.draft.experience == ExperienceLevel.INTERMEDIATE,
            onClick = { viewModel.selectExperience(ExperienceLevel.INTERMEDIATE) }
        )
        ChoiceCard(
            title = "Advanced",
            body = "3+ years. You know your numbers and chase small gains.",
            selected = state.draft.experience == ExperienceLevel.ADVANCED,
            onClick = { viewModel.selectExperience(ExperienceLevel.ADVANCED) }
        )
    }
}

@Composable
private fun EquipmentStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    StepTitle(
        eyebrow = "EQUIPMENT",
        title = "What can you train with?",
        subtitle = "We will bias exercise picks toward what you actually have."
    )
    ChoiceList {
        ChoiceCard(
            title = "Full gym",
            body = "Barbells, racks, cables and machines.",
            selected = state.draft.equipment == EquipmentAccess.FULL_GYM,
            onClick = { viewModel.selectEquipment(EquipmentAccess.FULL_GYM) }
        )
        ChoiceCard(
            title = "Dumbbells",
            body = "A dumbbell set and maybe a bench, at home or a small gym.",
            selected = state.draft.equipment == EquipmentAccess.DUMBBELLS,
            onClick = { viewModel.selectEquipment(EquipmentAccess.DUMBBELLS) }
        )
        ChoiceCard(
            title = "Bodyweight",
            body = "No equipment — floor, a bar if you are lucky.",
            selected = state.draft.equipment == EquipmentAccess.BODYWEIGHT,
            onClick = { viewModel.selectEquipment(EquipmentAccess.BODYWEIGHT) }
        )
    }
}

@Composable
private fun UnitsStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    StepTitle(
        eyebrow = "UNITS",
        title = "Kilograms or pounds?",
        subtitle = "Display only — your data is stored the same either way."
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        UnitCard(
            big = "kg",
            label = "KILOGRAMS",
            selected = state.draft.units == UnitSystem.KG,
            onClick = { viewModel.selectUnits(UnitSystem.KG) },
            modifier = Modifier.weight(1f)
        )
        UnitCard(
            big = "lb",
            label = "POUNDS",
            selected = state.draft.units == UnitSystem.LB,
            onClick = { viewModel.selectUnits(UnitSystem.LB) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun UnitCard(
    big: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .heightIn(min = 132.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) GymColors.PrimaryContainer
                else GymColors.SurfaceContainer
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) GymColors.Primary
                else GymColors.OutlineVariant,
                shape = RoundedCornerShape(16.dp)
            )
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            }
            .clickable(onClick = onClick)
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = big,
            style = MaterialTheme.typography.displayLarge.tabular(),
            fontWeight = FontWeight.Bold,
            color = if (selected) GymColors.Primary else GymColors.OnSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(text = label, style = GymMono.Small, color = GymColors.OnSurfaceVariant)
    }
}

@Composable
private fun BodyStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    val draft = state.draft
    val weightUnit = if (draft.units == UnitSystem.LB) "lb" else "kg"
    val heightUnit = if (draft.units == UnitSystem.LB) "in" else "cm"
    StepTitle(
        eyebrow = "BODY — OPTIONAL",
        title = "Where are you starting from?",
        subtitle = "Bodyweight powers relative-strength stats and progress " +
            "charts. Leave either blank to skip it."
    )
    BodyNumberField(
        label = "BODYWEIGHT ($weightUnit)",
        value = draft.bodyweightText,
        onValueChange = viewModel::setBodyweightText,
        error = OnboardingLogic.bodyweightError(draft),
        placeholder = if (draft.units == UnitSystem.LB) "165" else "75"
    )
    Spacer(Modifier.height(16.dp))
    BodyNumberField(
        label = "HEIGHT ($heightUnit)",
        value = draft.heightText,
        onValueChange = viewModel::setHeightText,
        error = OnboardingLogic.heightError(draft),
        placeholder = if (draft.units == UnitSystem.LB) "70" else "178"
    )
    Spacer(Modifier.height(16.dp))
    Text(
        text = "Stored on this device. Bodyweight also becomes your first " +
            "entry in Body metrics.",
        style = GymMono.XSmall,
        color = GymColors.OnSurfaceVariant
    )
}

@Composable
private fun BodyNumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    placeholder: String
) {
    Column {
        Text(text = label, style = GymMono.Small, color = GymColors.OnSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = value,
            onValueChange = { input ->
                // Digits plus one decimal separator; validation does the rest.
                onValueChange(input.filter { it.isDigit() || it == '.' || it == ',' })
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp),
            placeholder = {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.headlineLarge.tabular(),
                    color = GymColors.OnSurfaceVariant.copy(alpha = 0.45f)
                )
            },
            textStyle = MaterialTheme.typography.headlineLarge.tabular()
                .copy(color = GymColors.OnSurface),
            singleLine = true,
            isError = error != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GymColors.Primary,
                unfocusedBorderColor = GymColors.OutlineVariant,
                errorBorderColor = GymColors.Error,
                focusedContainerColor = GymColors.SurfaceContainer,
                unfocusedContainerColor = GymColors.SurfaceContainer,
                errorContainerColor = GymColors.SurfaceContainer,
                cursorColor = GymColors.Primary
            )
        )
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.Error
            )
        }
    }
}

@Composable
private fun RoutineStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    val recommendedId = OnboardingLogic.recommendedRoutineId(state.draft)
    StepTitle(
        eyebrow = "FIRST ROUTINE",
        title = "Pick your first workout",
        subtitle = "Starter templates you can edit anytime. " +
            "Not sure? Take the recommendation — or decide later."
    )
    ChoiceList {
        RoutineTemplates.all.forEach { template ->
            ChoiceCard(
                title = template.name,
                body = "${template.notes} · ${template.items.size} exercises",
                selected = state.draft.routineId == template.id,
                onClick = { viewModel.selectRoutine(template.id) },
                badge = if (template.id == recommendedId) "RECOMMENDED" else null
            )
        }
        ChoiceCard(
            title = "Decide later",
            body = "Browse the library and build your own first session.",
            selected = state.draft.routineId == null,
            onClick = { viewModel.selectRoutine(null) }
        )
    }
}

@Composable
private fun CameraStep(onRequestCamera: (() -> Unit)?) {
    StepTitle(
        eyebrow = "FORM CHECK",
        title = "Your camera is your coach",
        subtitle = "Point it at your set and GymCoach tracks your joints " +
            "to score depth, tempo and bar path on every rep."
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GymColors.SurfaceContainer)
            .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(16.dp))
            .padding(18.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = GymIcons.Lock,
            contentDescription = null,
            tint = GymColors.Primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.size(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "ON-DEVICE ONLY",
                style = GymMono.Small,
                color = GymColors.OnSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pose estimation runs entirely on your phone. " +
                    "Video is never uploaded, and you can revoke camera " +
                    "access anytime in system settings. Logging works " +
                    "fully without it.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }
    }
    if (onRequestCamera != null) {
        Spacer(Modifier.height(20.dp))
        GymSecondaryButton(
            text = "Enable camera",
            onClick = onRequestCamera,
            icon = GymIcons.Videocam,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Or tap Start training and enable it later from the Live tab.",
            style = GymMono.XSmall,
            color = GymColors.OnSurfaceVariant
        )
    }
}
