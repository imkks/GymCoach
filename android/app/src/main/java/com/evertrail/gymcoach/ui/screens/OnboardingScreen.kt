package com.evertrail.gymcoach.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import com.evertrail.gymcoach.ui.components.GymGroupedCard
import com.evertrail.gymcoach.ui.components.GymIconChip
import com.evertrail.gymcoach.ui.components.GymIcons
import com.evertrail.gymcoach.ui.components.GymPrimaryButton
import com.evertrail.gymcoach.ui.components.GymSecondaryButton
import com.evertrail.gymcoach.ui.components.rememberReducedMotion
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMotion
import com.evertrail.gymcoach.ui.theme.tabular

/**
 * First-launch onboarding, 6 steps: goal (welcome header folded in) →
 * experience → equipment → body (units toggle + optional
 * bodyweight/height) → first routine → camera-permission priming.
 * One question per screen: quiet progress segments, large selectable
 * rows grouped into hairline cards, sticky Continue. Self-contained:
 * step state lives in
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
            val reducedMotion = rememberReducedMotion()
            AnimatedContent(
                targetState = state.step,
                transitionSpec = {
                    if (reducedMotion) {
                        (EnterTransition.None togetherWith ExitTransition.None).using(null)
                    } else {
                        // Direction-aware: forward steps enter from the
                        // right, back steps from the left; exit faster
                        // than enter, one easing family.
                        val forward = targetState.ordinal > initialState.ordinal
                        val enterOffset: (Int) -> Int =
                            { full -> if (forward) full / 4 else -full / 4 }
                        val exitOffset: (Int) -> Int =
                            { full -> if (forward) -full / 4 else full / 4 }
                        ((slideInHorizontally(
                            tween(
                                GymMotion.SURFACE_ENTER_MS,
                                easing = GymMotion.EaseSurfaceEnter
                            ),
                            initialOffsetX = enterOffset
                        ) + fadeIn(
                            tween(
                                GymMotion.SURFACE_ENTER_MS,
                                easing = GymMotion.EaseSurfaceEnter
                            )
                        )) togetherWith (slideOutHorizontally(
                            tween(
                                GymMotion.SURFACE_EXIT_MS,
                                easing = GymMotion.EaseSurfaceExit
                            ),
                            targetOffsetX = exitOffset
                        ) + fadeOut(
                            tween(
                                GymMotion.SURFACE_EXIT_MS,
                                easing = GymMotion.EaseSurfaceExit
                            )
                        ))).using(null)
                    }
                },
                label = "onboardingStep"
            ) { step ->
                when (step) {
                    OnboardingStep.GOAL -> GoalStep(state, viewModel)
                    OnboardingStep.EXPERIENCE -> ExperienceStep(state, viewModel)
                    OnboardingStep.EQUIPMENT -> EquipmentStep(state, viewModel)
                    OnboardingStep.BODY -> BodyStep(state, viewModel)
                    OnboardingStep.ROUTINE -> RoutineStep(state, viewModel)
                    OnboardingStep.CAMERA -> CameraStep(onRequestCamera)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Form checks measure what the camera can see, " +
                    "and say what they cannot.",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
            GymPrimaryButton(
                text = when {
                    state.isSaving -> "Saving…"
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (state.step != OnboardingStep.first) {
            Box(
                modifier = Modifier
                    .size(48.dp)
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
        } else {
            Spacer(Modifier.size(48.dp))
        }
        // Quiet progress segments: volt up to the current step,
        // raised track after it. Short and centered, not a full-width bar.
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val reducedMotion = rememberReducedMotion()
            OnboardingStep.entries.forEachIndexed { index, step ->
                if (index > 0) Spacer(Modifier.size(6.dp))
                val fillFraction by animateFloatAsState(
                    targetValue = if (step.ordinal <= state.step.ordinal) {
                        1f
                    } else {
                        0f
                    },
                    animationSpec = if (reducedMotion) {
                        snap()
                    } else {
                        tween(
                            GymMotion.SURFACE_ENTER_MS,
                            easing = GymMotion.EaseSurfaceEnter
                        )
                    },
                    label = "onboardingProgress"
                )
                Box(
                    modifier = Modifier
                        .size(width = 24.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(GymColors.SurfaceContainerHighest)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = fillFraction
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .background(GymColors.Primary)
                    )
                }
            }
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
}

@Composable
private fun StepTitle(title: String, subtitle: String? = null) {
    Spacer(Modifier.height(40.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.displayLarge,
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

/**
 * Welcome, folded into the goal step as its header (no longer a step
 * of its own): headline + honest one-liner, then the first question
 * follows on the same screen.
 */
@Composable
private fun WelcomeHeader() {
    Spacer(Modifier.height(40.dp))
    Text(
        text = "Log your sets.\nCheck your form.",
        style = MaterialTheme.typography.displayLarge,
        color = GymColors.OnSurface
    )
    Spacer(Modifier.height(12.dp))
    Text(
        text = "Track every set, and check the form the camera can " +
            "actually measure. A few quick questions — skip anything, " +
            "you can change it all later.",
        style = MaterialTheme.typography.bodyMedium,
        color = GymColors.OnSurfaceVariant
    )
    Spacer(Modifier.height(32.dp))
}

/**
 * Large selectable row inside a grouped card: icon chip, title and
 * body. Selected gets a raised fill, a volt hairline, and a volt
 * check — the one volt element on a question screen besides
 * Continue. Unselected rows sit directly on the card surface.
 */
@Composable
private fun ChoiceCard(
    title: String,
    body: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    icon: ImageVector = GymIcons.Dumbbell
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) GymColors.Raised
                else androidx.compose.ui.graphics.Color.Transparent
            )
            .border(
                width = 1.dp,
                color = if (selected) {
                    GymColors.Primary
                } else {
                    androidx.compose.ui.graphics.Color.Transparent
                },
                shape = RoundedCornerShape(12.dp)
            )
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GymIconChip(icon = icon)
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (selected) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        }
                    ),
                    color = GymColors.OnSurface
                )
                if (badge != null) {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelMedium,
                        color = GymColors.OnSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(GymColors.Raised)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
        }
        if (selected) {
            Spacer(Modifier.size(12.dp))
            Icon(
                imageVector = GymIcons.CheckCircle,
                contentDescription = "Selected",
                tint = GymColors.Primary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun ChoiceList(content: @Composable () -> Unit) {
    // One grouped card per question; rows inset so the selected
    // volt hairline reads as a pill inside the card.
    GymGroupedCard {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun GoalStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    WelcomeHeader()
    Text(
        text = "What are you training for?",
        style = MaterialTheme.typography.titleLarge,
        color = GymColors.OnSurface
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = "This tunes progression suggestions and what we surface first.",
        style = MaterialTheme.typography.bodyMedium,
        color = GymColors.OnSurfaceVariant
    )
    Spacer(Modifier.height(24.dp))
    ChoiceList {
        ChoiceCard(
            title = "Build strength",
            icon = GymIcons.Dumbbell,
            body = "Heavier squats, bench and deadlifts. Low reps, long rests.",
            selected = state.draft.goal == TrainingGoal.STRENGTH,
            onClick = { viewModel.selectGoal(TrainingGoal.STRENGTH) }
        )
        ChoiceCard(
            title = "Build muscle",
            icon = GymIcons.Bolt,
            body = "Hypertrophy volume across every muscle group.",
            selected = state.draft.goal == TrainingGoal.MUSCLE,
            onClick = { viewModel.selectGoal(TrainingGoal.MUSCLE) }
        )
        ChoiceCard(
            title = "Lose fat",
            icon = GymIcons.Chart,
            body = "Keep muscle and performance while bodyweight trends down.",
            selected = state.draft.goal == TrainingGoal.FAT_LOSS,
            onClick = { viewModel.selectGoal(TrainingGoal.FAT_LOSS) }
        )
        ChoiceCard(
            title = "General fitness",
            icon = GymIcons.Home,
            body = "A bit of everything: strong, fit and consistent.",
            selected = state.draft.goal == TrainingGoal.GENERAL,
            onClick = { viewModel.selectGoal(TrainingGoal.GENERAL) }
        )
    }
}

@Composable
private fun ExperienceStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    StepTitle(
        title = "How long have you been lifting?",
        subtitle = "Honest answers get better starting weights and routines."
    )
    ChoiceList {
        ChoiceCard(
            title = "Beginner",
            icon = GymIcons.Play,
            body = "Under a year, or getting back into it after a break.",
            selected = state.draft.experience == ExperienceLevel.BEGINNER,
            onClick = { viewModel.selectExperience(ExperienceLevel.BEGINNER) }
        )
        ChoiceCard(
            title = "Intermediate",
            icon = GymIcons.Chart,
            body = "1–3 years of consistent training.",
            selected = state.draft.experience == ExperienceLevel.INTERMEDIATE,
            onClick = { viewModel.selectExperience(ExperienceLevel.INTERMEDIATE) }
        )
        ChoiceCard(
            title = "Advanced",
            icon = GymIcons.Trophy,
            body = "3+ years. You know your numbers and chase small gains.",
            selected = state.draft.experience == ExperienceLevel.ADVANCED,
            onClick = { viewModel.selectExperience(ExperienceLevel.ADVANCED) }
        )
    }
}

@Composable
private fun EquipmentStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    StepTitle(
        title = "What can you train with?",
        subtitle = "We will bias exercise picks toward what you actually have."
    )
    ChoiceList {
        ChoiceCard(
            title = "Full gym",
            icon = GymIcons.List,
            body = "Barbells, racks, cables and machines.",
            selected = state.draft.equipment == EquipmentAccess.FULL_GYM,
            onClick = { viewModel.selectEquipment(EquipmentAccess.FULL_GYM) }
        )
        ChoiceCard(
            title = "Dumbbells",
            icon = GymIcons.Dumbbell,
            body = "A dumbbell set and maybe a bench, at home or a small gym.",
            selected = state.draft.equipment == EquipmentAccess.DUMBBELLS,
            onClick = { viewModel.selectEquipment(EquipmentAccess.DUMBBELLS) }
        )
        ChoiceCard(
            title = "Bodyweight",
            icon = GymIcons.BodyScan,
            body = "No equipment — floor, a bar if you are lucky.",
            selected = state.draft.equipment == EquipmentAccess.BODYWEIGHT,
            onClick = { viewModel.selectEquipment(EquipmentAccess.BODYWEIGHT) }
        )
    }
}

/**
 * Units, folded into the body step as a quiet segmented toggle above
 * the fields it labels. Switching converts entered values (see
 * OnboardingLogic.withUnits), so typed numbers are never silently
 * reinterpreted. Display only — data is stored the same either way.
 */
@Composable
private fun UnitsToggle(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GymColors.SurfaceContainer)
            .padding(4.dp)
            .semantics { contentDescription = "Units" },
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val options = listOf(
            UnitSystem.KG to "Kilograms",
            UnitSystem.LB to "Pounds"
        )
        options.forEach { (units, label) ->
            val isSelected = state.draft.units == units
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isSelected) {
                            GymColors.Raised
                        } else {
                            GymColors.SurfaceContainer
                        }
                    )
                    .clickable { viewModel.selectUnits(units) }
                    .semantics {
                        role = Role.RadioButton
                        selected = isSelected
                    }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) {
                        GymColors.OnSurface
                    } else {
                        GymColors.OnSurfaceVariant
                    },
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BodyStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    val draft = state.draft
    val weightUnit = if (draft.units == UnitSystem.LB) "lb" else "kg"
    val heightUnit = if (draft.units == UnitSystem.LB) "in" else "cm"
    StepTitle(
        title = "Where are you starting from?",
        subtitle = "Bodyweight powers relative-strength stats and progress " +
            "charts. Leave either blank to skip it. Units are display only."
    )
    GymGroupedCard {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
    UnitsToggle(state, viewModel)
    BodyNumberField(
        label = "Bodyweight ($weightUnit)",
        value = draft.bodyweightText,
        onValueChange = viewModel::setBodyweightText,
        error = OnboardingLogic.bodyweightError(draft),
        placeholder = if (draft.units == UnitSystem.LB) "165" else "75"
    )
    BodyNumberField(
        label = "Height ($heightUnit)",
        value = draft.heightText,
        onValueChange = viewModel::setHeightText,
        error = OnboardingLogic.heightError(draft),
        placeholder = if (draft.units == UnitSystem.LB) "70" else "178"
    )
    Text(
        text = "Stored on this device. Bodyweight also becomes your first " +
            "entry in Body metrics.",
        style = MaterialTheme.typography.bodySmall,
        color = GymColors.OnSurfaceVariant
    )
    }
    }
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
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = GymColors.OnSurfaceVariant)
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
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GymColors.Outline,
                unfocusedBorderColor = GymColors.Hairline,
                errorBorderColor = GymColors.Error,
                focusedContainerColor = GymColors.Background,
                unfocusedContainerColor = GymColors.Background,
                errorContainerColor = GymColors.Background,
                cursorColor = GymColors.OnSurface
            )
        )
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.Error
            )
        }
    }
}

@Composable
private fun RoutineStep(state: OnboardingUiState, viewModel: OnboardingViewModel) {
    val recommendedId = OnboardingLogic.recommendedRoutineId(state.draft)
    StepTitle(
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
                badge = if (template.id == recommendedId) "Recommended" else null
            )
        }
        ChoiceCard(
            title = "Decide later",
            icon = GymIcons.Search,
            body = "Browse the library and build your own first session.",
            selected = state.draft.routineId == null,
            onClick = { viewModel.selectRoutine(null) }
        )
    }
}

@Composable
private fun CameraStep(onRequestCamera: (() -> Unit)?) {
    StepTitle(
        title = "Form checks use your camera",
        subtitle = "Point it at your set and GymCoach tracks your joints " +
            "to check the reps it can measure. Supported lifts get a " +
            "full, limited, or basic check depending on the reference."
    )
    GymGroupedCard {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GymIconChip(icon = GymIcons.Lock)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "On your phone",
                style = MaterialTheme.typography.titleMedium,
                color = GymColors.OnSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pose estimation runs on your phone and video is " +
                    "not uploaded. Only set measurements are sent if you " +
                    "use the AI coach. You can revoke camera access " +
                    "anytime in system settings; logging works without it.",
                style = MaterialTheme.typography.bodyMedium,
                color = GymColors.OnSurfaceVariant
            )
        }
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
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Or tap Start training and enable it later from the Coach tab.",
            style = MaterialTheme.typography.bodySmall,
            color = GymColors.OnSurfaceVariant
        )
    }
}
