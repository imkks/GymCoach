package com.evertrail.gymcoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.evertrail.gymcoach.core.modules.AppModule
import com.evertrail.gymcoach.core.modules.ModuleConfig
import com.evertrail.gymcoach.core.modules.ModulePreset
import com.evertrail.gymcoach.ui.components.*
import com.evertrail.gymcoach.ui.theme.GymColors
import com.evertrail.gymcoach.ui.theme.GymMono

/**
 * `Profile -> Modules & Features` screen (openGym anti-bloat pattern).
 * Switching a module OFF hides its UI everywhere without deleting any underlying Room data.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModulesScreen(
    modules: ModuleConfig,
    onApplyPreset: (ModulePreset) -> Unit,
    onToggleModule: (AppModule, Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activePreset = modules.activePreset()
    val grouped = AppModule.entries.groupBy { it.group }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GymColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GymIconCircleButton(
                icon = GymIcons.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                size = 38.dp
            )
            Column {
                Text(
                    text = "Modules & Features",
                    style = MaterialTheme.typography.headlineMedium,
                    color = GymColors.OnSurface
                )
                Text(
                    text = "${activePreset.label} • ${modules.enabledCount()}/${AppModule.entries.size} enabled",
                    style = GymMono.XSmall,
                    color = GymColors.Primary
                )
            }
        }

        StatusBanner(
            title = "Nothing Is Ever Deleted",
            text = "Turning a module off hides its screens, badges, and notifications. All workout history, form scores, and body data stay safely stored in Room.",
            tone = BannerTone.NEUTRAL,
            icon = GymIcons.Lock
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Presets", style = MaterialTheme.typography.titleMedium, color = GymColors.OnSurface)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(ModulePreset.JUST_LIFTING, ModulePreset.ATHLETE, ModulePreset.FULL_STUDIO).forEach { preset ->
                    GymPillChip(
                        label = preset.label,
                        selected = activePreset == preset,
                        onClick = { onApplyPreset(preset) }
                    )
                }
            }
            Text(
                text = activePreset.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = GymColors.OnSurfaceVariant
            )
        }

        grouped.forEach { (groupName, items) ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = groupName,
                    style = MaterialTheme.typography.titleMedium,
                    color = GymColors.OnSurface
                )
                GymCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                    items.forEachIndexed { idx, mod ->
                        val enabled = modules.isOn(mod)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = mod.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = GymColors.OnSurface
                                )
                                Text(
                                    text = mod.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GymColors.OnSurfaceVariant
                                )
                            }
                            Switch(
                                checked = enabled,
                                onCheckedChange = { onToggleModule(mod, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = GymColors.OnPrimary,
                                    checkedTrackColor = GymColors.Primary,
                                    uncheckedThumbColor = GymColors.OnSurfaceVariant,
                                    uncheckedTrackColor = GymColors.SurfaceContainerHighest
                                )
                            )
                        }
                        if (idx != items.lastIndex) {
                            HorizontalDivider(thickness = 0.5.dp, color = GymColors.OutlineVariant)
                        }
                    }
                }
            }
        }
    }
}
