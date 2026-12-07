package com.tamerslab.settings.ui.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tamerslab.R
import com.tamerslab.di.TamersLabApplication
import com.tamerslab.settings.data.DebugFarmIsland
import com.tamerslab.ui.theme.TextPrimaryOnDark
import com.tamerslab.ui.theme.TextSecondaryOnDark

/**
 * TEMPORARY games-research picker (2026-12-05): choose one of the placeholder Digimon Story:
 * Cyber Sleuth DigiFarm island GLBs instead of the shipped island. Only reachable from Debug
 * sections; the repository ignores the write when the master Debug switch is off, and it returns
 * to [DebugFarmIsland.DEFAULT] when Debug is turned off. Remove together with the
 * `assets/digifarm/cs_islands/` placeholder — see `analysis/cs-isle/REMOVAL.md`.
 */
@Composable
fun DebugFarmIslandDialog(onDismiss: () -> Unit) {
    val application = LocalContext.current.applicationContext as? TamersLabApplication ?: return
    val repository = application.container.debugSettingsRepository
    val settings by repository.state.collectAsStateWithLifecycle()
    // Fail-closed: never render the placeholder picker when the master Debug switch is off.
    if (!settings.enabled) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_debug_farm_island_title)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.settings_debug_farm_island_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondaryOnDark,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                DebugFarmIsland.entries.forEach { island ->
                    val selected = settings.farmIsland == island
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { repository.setFarmIsland(island) },
                            )
                            .padding(vertical = 6.dp),
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(
                            text = farmIslandLabel(island),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimaryOnDark,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_debug_farm_island_close))
            }
        },
    )
}

@Composable
private fun farmIslandLabel(island: DebugFarmIsland): String = when (island) {
    DebugFarmIsland.DEFAULT -> stringResource(R.string.settings_debug_farm_island_shipped)
    else -> stringResource(R.string.settings_debug_farm_island_cs, island.ordinal)
}
