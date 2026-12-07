package com.tamerslab.transfer.ui.vpet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tamerslab.BuildConfig
import com.tamerslab.R
import com.tamerslab.components.CyberPanel
import com.tamerslab.components.VitalButton
import com.tamerslab.components.VitalButtonStyle
import com.tamerslab.components.VitalSectionHeader
import com.tamerslab.components.rememberDebugSettings
import com.tamerslab.domain.vpet.VpetPendingRead
import com.tamerslab.hardware.vpet.VpetModel
import com.tamerslab.ui.theme.SurfaceStroke
import com.tamerslab.ui.theme.TextPrimaryOnDark
import com.tamerslab.ui.theme.TextSecondaryOnDark
import com.tamerslab.ui.theme.VitalCyan

private const val VISIBLE_LOG_LINES = 80

/**
 * Device tab: the hardware side of the V-Pet origin.
 *
 * Model, connection, read, protocol log and the experimental write panel keep the behaviour they
 * had in the old single column; only their place in the workspace changed.
 */
@Composable
internal fun VpetDeviceTab(
    coordinator: VpetReadCoordinator,
    importing: Boolean,
    pendingFromResult: VpetPendingRead?,
    logExpanded: Boolean,
    onToggleLog: () -> Unit,
    onImport: () -> Unit,
    onMapResultPending: () -> Unit,
    onDiscardResultPending: () -> Unit,
    onDismissResult: () -> Unit,
    writeCandidateId: String?,
    modifier: Modifier = Modifier,
) {
    // Sending a Digimon back to the V-Pet is still an unvalidated, experimental transfer: the
    // panel only exists under the master Debug switch.
    val debugEnabled = rememberDebugSettings().enabled
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "vpet-model") { VpetModelSelector(coordinator) }
        item(key = "vpet-connection") { VpetConnectionPanel(coordinator) }
        item(key = "vpet-read") { VpetReadPanel(coordinator) }
        item(key = "vpet-log") {
            VpetProtocolLogPanel(coordinator, expanded = logExpanded, onToggle = onToggleLog)
        }
        coordinator.result?.let { result ->
            item(key = "vpet-result") {
                VpetResultCard(
                    result = result,
                    simulated = coordinator.simulatedRead,
                    importing = importing,
                    pending = pendingFromResult,
                    onImport = onImport,
                    onMapSpecies = onMapResultPending,
                    onDiscardPending = onDiscardResultPending,
                    onDismiss = onDismissResult,
                )
            }
        }
        coordinator.failure?.let { failure ->
            item(key = "vpet-failure") { VpetFailurePanel(failure) }
        }
        if (BuildConfig.DEBUG) {
            item(key = "vpet-debug") { VpetDebugPanel(coordinator) }
        }
        if (debugEnabled) {
            item(key = "vpet-write") {
                VpetWritePanel(coordinator, initialCandidateId = writeCandidateId)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VpetModelSelector(coordinator: VpetReadCoordinator) {
    CyberPanel(Modifier.fillMaxWidth()) {
        VitalSectionHeader(
            title = stringResource(R.string.vpet_model_title),
            detail = coordinator.learnedVersion(coordinator.selectedModel)?.let { version ->
                stringResource(R.string.vpet_model_learned_version, version)
            },
        )
        Text(
            text = stringResource(R.string.vpet_model_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondaryOnDark,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            VpetModel.entries.forEach { model ->
                FilterChip(
                    selected = model == coordinator.selectedModel,
                    onClick = { coordinator.selectModel(model) },
                    enabled = !coordinator.isReading,
                    label = { Text(model.displayName) },
                )
            }
        }
    }
}

@Composable
private fun VpetReadPanel(coordinator: VpetReadCoordinator) {
    CyberPanel(Modifier.fillMaxWidth(), active = coordinator.canRead) {
        VitalSectionHeader(
            title = stringResource(R.string.vpet_read_title),
            detail = if (coordinator.isReading) {
                stringResource(R.string.vpet_reading, coordinator.progress)
            } else null,
        )
        coordinator.lastStatusLine?.takeIf { it.isNotBlank() }?.let { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondaryOnDark,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (coordinator.isReading) {
            LinearProgressIndicator(
                progress = { coordinator.progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = VitalCyan,
                trackColor = SurfaceStroke,
            )
            VitalButton(
                onClick = coordinator::stopRead,
                style = VitalButtonStyle.DESTRUCTIVE,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.vpet_stop))
            }
        } else {
            VitalButton(
                onClick = { coordinator.startRead() },
                enabled = coordinator.canRead,
                style = VitalButtonStyle.PRIMARY,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        if (coordinator.result != null) R.string.vpet_read_again
                        else R.string.vpet_read
                    )
                )
            }
            Text(
                text = stringResource(
                    if (coordinator.isConnected) R.string.vpet_read_hint
                    else R.string.vpet_read_connect_first
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondaryOnDark,
            )
        }
    }
}

@Composable
private fun VpetProtocolLogPanel(
    coordinator: VpetReadCoordinator,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    CyberPanel(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VitalSectionHeader(
                title = stringResource(R.string.vpet_log_title),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onToggle) {
                Text(
                    stringResource(
                        if (expanded) R.string.vpet_log_hide else R.string.vpet_log_show
                    )
                )
            }
        }
        if (expanded) {
            if (coordinator.protocolLog.isEmpty()) {
                Text(
                    text = stringResource(R.string.vpet_log_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondaryOnDark,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    coordinator.protocolLog.takeLast(VISIBLE_LOG_LINES).forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = TextSecondaryOnDark,
                        )
                    }
                }
            }
        } else {
            Text(
                text = stringResource(R.string.vpet_log_lines, coordinator.protocolLog.size),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondaryOnDark,
            )
        }
    }
}

@Composable
private fun VpetDebugPanel(coordinator: VpetReadCoordinator) {
    CyberPanel(Modifier.fillMaxWidth()) {
        VitalSectionHeader(title = stringResource(R.string.vpet_debug_title))
        Text(
            text = stringResource(R.string.vpet_debug_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondaryOnDark,
        )
        VitalButton(
            onClick = { coordinator.simulateRead() },
            enabled = !coordinator.isReading,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.vpet_simulate_read))
        }
    }
}
