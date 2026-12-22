package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.core.modules.AppModule
import com.evertrail.gymcoach.core.modules.ModuleConfig
import com.evertrail.gymcoach.core.units.AppThemeMode
import com.evertrail.gymcoach.core.units.LengthUnit
import com.evertrail.gymcoach.core.units.WeightUnit
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.tracker.RestAlarmMode
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono
import java.util.Locale

/**
 * Clean consumer-facing Profile Hub separating everyday preferences (Body Profile, Units, Theme,
 * Modules, Rest Alarms) from developer/ML diagnostics (`ProfileEngineLabScreen`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileHubScreen(
    bodyProfile: BodyProfile?,
    modules: ModuleConfig,
    weightUnit: WeightUnit,
    lengthUnit: LengthUnit,
    themeMode: AppThemeMode,
    restAlarmMode: RestAlarmMode,
    providerName: String,
    hasApiKey: Boolean,
    remoteCatalogCount: Int,
    onOpenBodyScan: () -> Unit,
    onOpenModules: () -> Unit,
    onOpenEngineLab: () -> Unit,
    onOpenGymPlaces: () -> Unit = {},
    activePlaceSummary: String = "",
    onWeightUnitChange: (WeightUnit) -> Unit,
    onLengthUnitChange: (LengthUnit) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onRestAlarmModeChange: (RestAlarmMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Profile",
                style = MaterialTheme.typography.headlineLarge,
                color = GymColors.OnSurface
            )
            Text(
                text = "Calibration, preferences, modules & diagnostics",
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }

        // Body Profile Calibration Card
        GymCard(onClick = onOpenBodyScan) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (bodyProfile != null) GymIcons.CheckCircle else GymIcons.Warning,
                            contentDescription = null,
                            tint = if (bodyProfile != null) GymColors.Success else GymColors.Warning,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (bodyProfile != null) "Body Profile Active" else "Calibrate Body Profile",
                            style = MaterialTheme.typography.titleMedium,
                            color = GymColors.OnSurface
                        )
                    }
                    Text(
                        text = if (bodyProfile != null) {
                            String.format(
                                Locale.US,
                                "%.0f cm • Femur/Torso %.2f • %s",
                                bodyProfile.heightCm,
                                bodyProfile.thighToTorso,
                                bodyProfile.scanMethod
                            )
                        } else {
                            "One-time 5s scan tunes squat & deadlift thresholds"
                        },
                        style = GymMono.XSmall,
                        color = GymColors.OnSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(GymColors.SurfaceContainerHigh)
                        .border(1.dp, GymColors.OutlineVariant, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = if (bodyProfile != null) "Re-scan" else "Setup",
                        style = MaterialTheme.typography.labelMedium,
                        color = GymColors.Primary
                    )
                }
            }
        }

        // Units & Theme Preferences
        GymCard {
            Text("Units & Appearance", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
            Text("Weight Unit", style = MaterialTheme.typography.labelMedium, color = GymColors.OnSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WeightUnit.entries.forEach { u ->
                    GymPillChip(u.label.uppercase(), selected = weightUnit == u, onClick = { onWeightUnitChange(u) })
                }
            }
            Text("Length Unit", style = MaterialTheme.typography.labelMedium, color = GymColors.OnSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LengthUnit.entries.forEach { u ->
                    GymPillChip(u.label.uppercase(), selected = lengthUnit == u, onClick = { onLengthUnitChange(u) })
                }
            }
            Text("Theme", style = MaterialTheme.typography.labelMedium, color = GymColors.OnSurfaceVariant)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppThemeMode.entries.forEach { mode ->
                    GymPillChip(mode.label, selected = themeMode == mode, onClick = { onThemeModeChange(mode) })
                }
            }
        }

        // Rest Timer Alarms
        GymCard {
            Text("Rest Timer Alarm", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RestAlarmMode.entries.forEach { mode ->
                    GymPillChip(mode.label, selected = restAlarmMode == mode, onClick = { onRestAlarmModeChange(mode) })
                }
            }
        }

        // Feature Hubs
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Customize & Advanced", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)

            SettingsNavCard(
                icon = GymIcons.Dumbbell,
                title = "Gyms & Equipment",
                subtitle = activePlaceSummary.ifBlank { "Bars, plates, dumbbells & custom machine stacks" },
                onClick = onOpenGymPlaces
            )

            SettingsNavCard(
                icon = GymIcons.CustomTune,
                title = "Modules & Features",
                subtitle = "${modules.activePreset().label} preset • ${modules.enabledCount()}/${AppModule.entries.size} enabled",
                onClick = onOpenModules
            )

            SettingsNavCard(
                icon = GymIcons.AiSparkle,
                title = "AI Coach, Keys & Media",
                subtitle = "$providerName (${if (hasApiKey) "encrypted key saved" else "offline mode"}) • $remoteCatalogCount R2 lifts",
                onClick = onOpenEngineLab
            )

            SettingsNavCard(
                icon = GymIcons.Verified,
                title = "Engine Lab & Diagnostics",
                subtitle = "Pose runtimes, GPU guard, benchmarks & JSON overrides",
                onClick = onOpenEngineLab
            )
        }
    }
}

@Composable
private fun SettingsNavCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    GymCard(
        onClick = onClick,
        containerColor = GymColors.SurfaceContainerLow,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(GymColors.SurfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = GymColors.Primary, modifier = Modifier.size(20.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
                    Text(subtitle, style = GymMono.XSmall, color = GymColors.OnSurfaceVariant)
                }
            }
            Icon(
                imageVector = GymIcons.ChevronRight,
                contentDescription = null,
                tint = GymColors.OnSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
