package com.tamerslab.transfer.ui.vpet

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.tamerslab.R
import com.tamerslab.components.CyberPanel
import com.tamerslab.components.VitalButton
import com.tamerslab.components.VitalButtonStyle
import com.tamerslab.components.VitalSectionHeader
import com.tamerslab.di.TamersLabApplication
import com.tamerslab.domain.vpet.VpetWriteCandidate
import com.tamerslab.hardware.vpet.write.VpetCompatibility
import com.tamerslab.ui.theme.StatusGreen
import com.tamerslab.ui.theme.StatusRed
import com.tamerslab.ui.theme.SurfaceStroke
import com.tamerslab.ui.theme.TextPrimaryOnDark
import com.tamerslab.ui.theme.TextSecondaryOnDark
import com.tamerslab.ui.theme.VitalCyan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val LOG_TAG = "VpetWrite"

/**
 * "Transfer back to the V-Pet" panel: the experimental DM20 write path.
 *
 * The panel lists imported partners that carry provenance (the persisted V-Pet profile), checks
 * the documented compatibility verdict for the currently selected target model, and only allows a
 * send after the user explicitly acknowledges that the frame is experimental. Every outcome shown
 * here comes from [VpetReadCoordinator]: the panel itself never claims a transfer happened. When
 * the coordinator reports [VpetWriteState.SENT_UNVERIFIED] the device contents are still unknown;
 * only a read-back can move the flow to [VpetWriteState.VERIFIED].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VpetWritePanel(
    coordinator: VpetReadCoordinator,
    modifier: Modifier = Modifier,
    /** Inspector hand-off: open the panel with this partner already selected. */
    initialCandidateId: String? = null,
) {
    val context = LocalContext.current
    val repository = remember(context) {
        (context.applicationContext as TamersLabApplication).container.vpetRepository
    }
    var candidates by remember { mutableStateOf<List<VpetWriteCandidate>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectedId by remember { mutableStateOf<String?>(null) }

    // Explicit safety confirmation for an Experimental compatibility verdict. It is never
    // persisted and must be re-ticked for every partner: switching the selection clears it.
    var acknowledged by remember { mutableStateOf(false) }

    LaunchedEffect(initialCandidateId) {
        loading = true
        try {
            candidates = withContext(Dispatchers.IO) { repository.writeCandidates() }
            if (initialCandidateId != null) {
                selectedId = candidates.firstOrNull { it.individualId == initialCandidateId }?.individualId
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(LOG_TAG, "V-Pet write candidates could not be loaded", failure)
            candidates = emptyList()
        } finally {
            loading = false
        }
    }

    LaunchedEffect(selectedId) { acknowledged = false }

    CyberPanel(modifier.fillMaxWidth()) {
        VitalSectionHeader(title = stringResource(R.string.vpet_write_title))
        Text(
            text = stringResource(R.string.vpet_write_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondaryOnDark,
        )
        Text(
            text = stringResource(R.string.vpet_write_device_state),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondaryOnDark,
        )
        when {
            loading -> CircularProgressIndicator()
            candidates.isEmpty() -> Text(
                text = stringResource(R.string.vpet_write_no_candidates),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondaryOnDark,
            )
            else -> FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                candidates.forEach { candidate ->
                    FilterChip(
                        selected = candidate.individualId == selectedId,
                        onClick = {
                            selectedId = candidate.individualId
                            // Reset synchronously as well: the LaunchedEffect below would only
                            // clear it after the next recomposition, leaving a one-frame window
                            // in which the previous acknowledgement could enable the send.
                            acknowledged = false
                        },
                        enabled = !coordinator.isWriting,
                        label = { Text(candidate.displayName) },
                    )
                }
            }
        }
        val candidate = candidates.firstOrNull { it.individualId == selectedId }
        if (candidate != null) {
            VpetWriteCandidateSection(
                coordinator = coordinator,
                candidate = candidate,
                acknowledged = acknowledged,
                onAcknowledgedChange = { acknowledged = it },
            )
        }
    }
}

/** Compatibility verdict, explicit experimental gate, send control and the reported outcome. */
@Composable
private fun VpetWriteCandidateSection(
    coordinator: VpetReadCoordinator,
    candidate: VpetWriteCandidate,
    acknowledged: Boolean,
    onAcknowledgedChange: (Boolean) -> Unit,
) {
    val compatibility = coordinator.writeCompatibility(candidate)
    Text(
        text = stringResource(R.string.vpet_write_target, coordinator.selectedModel.displayName),
        style = MaterialTheme.typography.bodySmall,
        color = TextPrimaryOnDark,
    )
    when (compatibility) {
        is VpetCompatibility.Experimental -> Text(
            text = stringResource(R.string.vpet_write_experimental),
            style = MaterialTheme.typography.bodySmall,
            color = StatusRed,
        )
        is VpetCompatibility.Unsupported -> Text(
            text = stringResource(R.string.vpet_write_unsupported, compatibility.reason),
            style = MaterialTheme.typography.bodySmall,
            color = StatusRed,
        )
        is VpetCompatibility.RequiresConversion -> Text(
            text = stringResource(R.string.vpet_write_unsupported, compatibility.reason),
            style = MaterialTheme.typography.bodySmall,
            color = StatusRed,
        )
        VpetCompatibility.Supported -> Text(
            text = stringResource(R.string.vpet_write_compatible),
            style = MaterialTheme.typography.bodySmall,
            color = StatusGreen,
        )
    }
    if (compatibility is VpetCompatibility.Experimental) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = acknowledged,
                onCheckedChange = onAcknowledgedChange,
                enabled = !coordinator.isWriting,
            )
            Text(
                text = stringResource(R.string.vpet_write_acknowledge),
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimaryOnDark,
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (coordinator.isWriting) {
        LinearProgressIndicator(
            progress = { coordinator.writeProgress / 100f },
            modifier = Modifier.fillMaxWidth(),
            color = VitalCyan,
            trackColor = SurfaceStroke,
        )
        Text(
            text = stringResource(R.string.vpet_write_sending, coordinator.writeProgress),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondaryOnDark,
        )
        VitalButton(
            onClick = coordinator::clearWrite,
            style = VitalButtonStyle.DESTRUCTIVE,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.vpet_write_cancel))
        }
    } else {
        // Sending stays impossible while the verdict is Experimental until the acknowledgement
        // is ticked; unsupported/conversion verdicts can never send.
        val acknowledgementSatisfied = when (compatibility) {
            VpetCompatibility.Supported -> true
            is VpetCompatibility.Experimental -> acknowledged
            is VpetCompatibility.Unsupported, is VpetCompatibility.RequiresConversion -> false
        }
        val sendEnabled = coordinator.isConnected && !coordinator.isReading &&
            acknowledgementSatisfied
        VitalButton(
            onClick = { coordinator.startWrite(candidate, allowExperimental = acknowledged) },
            enabled = sendEnabled,
            style = VitalButtonStyle.PRIMARY,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.vpet_write_send))
        }
        if (!coordinator.isConnected) {
            Text(
                text = stringResource(R.string.vpet_write_requires_connection),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondaryOnDark,
            )
        }
    }
    VpetWriteResultSection(coordinator)
    if (coordinator.writeCommands.isNotEmpty()) {
        Text(
            text = stringResource(R.string.vpet_write_frame_title),
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondaryOnDark,
        )
        Text(
            text = coordinator.writeCommands.last(),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = TextSecondaryOnDark,
        )
    }
}

/** Renders only the outcome the coordinator reported; never an inferred success. */
@Composable
private fun VpetWriteResultSection(coordinator: VpetReadCoordinator) {
    when (coordinator.writeState) {
        VpetWriteState.IDLE, VpetWriteState.SENDING -> Unit
        VpetWriteState.SENT_UNVERIFIED -> {
            Text(
                text = stringResource(R.string.vpet_write_sent_unverified),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondaryOnDark,
            )
            VitalButton(
                onClick = { coordinator.beginWriteVerification() },
                enabled = coordinator.canRead,
                style = VitalButtonStyle.PRIMARY,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.vpet_write_verify))
            }
        }
        VpetWriteState.VERIFIED -> Text(
            text = stringResource(R.string.vpet_write_verified),
            style = MaterialTheme.typography.bodySmall,
            color = StatusGreen,
        )
        VpetWriteState.MISMATCH -> Text(
            text = stringResource(
                R.string.vpet_write_mismatch,
                coordinator.writeMessage.orEmpty(),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = StatusRed,
        )
        VpetWriteState.FAILED -> Text(
            text = stringResource(R.string.vpet_write_failed, coordinator.writeMessage.orEmpty()),
            style = MaterialTheme.typography.bodySmall,
            color = StatusRed,
        )
        VpetWriteState.UNSUPPORTED -> Text(
            text = stringResource(
                R.string.vpet_write_unsupported,
                coordinator.writeMessage.orEmpty(),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = StatusRed,
        )
    }
    if (coordinator.writeState != VpetWriteState.IDLE && !coordinator.isWriting) {
        TextButton(onClick = coordinator::clearWrite) {
            Text(stringResource(R.string.vpet_write_clear))
        }
    }
}
