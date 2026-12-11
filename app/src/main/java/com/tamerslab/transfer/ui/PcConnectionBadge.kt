package com.tamerslab.transfer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tamerslab.R
import com.tamerslab.di.TamersLabApplication
import com.tamerslab.domain.transfer.CompanionConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Small live instrument row: the PC is either paired and reachable on the local network or not.
 * It always renders, so an unpaired device still has one visible entry point; tapping it opens
 * the pairing/setup dialog instead of hiding management in a disconnected screen.
 */
@Composable
internal fun PcConnectionBadge(onManage: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = context.applicationContext as TamersLabApplication
    val lifecycleOwner = LocalLifecycleOwner.current
    var connections by remember { mutableStateOf<List<CompanionConnection>?>(null) }
    var online by remember { mutableStateOf<Boolean?>(null) }
    var misses by remember { mutableIntStateOf(0) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                try {
                    val found = app.container.localCompanion.connections()
                    connections = found
                    if (found.isEmpty()) {
                        online = null
                        misses = 0
                    } else if (app.container.localCompanion.anyReachable(found.map { it.connectionId })) {
                        misses = 0
                        online = true
                    } else {
                        // One missed probe is usually Wi-Fi power-save or a disk walk on the PC;
                        // only a second consecutive miss flips the badge to offline.
                        misses++
                        if (misses >= 2) online = false
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    misses++
                    if (connections == null || misses >= 2) online = false
                }
                delay(5_000)
            }
        }
    }
    val paired = connections?.isNotEmpty() == true
    val state = when {
        connections == null -> if (online == false) ConnectionState.OFFLINE else ConnectionState.CHECKING
        !paired -> ConnectionState.UNPAIRED
        online == true -> ConnectionState.CONNECTED
        online == false -> ConnectionState.OFFLINE
        else -> ConnectionState.CHECKING
    }
    val color = when (state) {
        ConnectionState.CONNECTED -> MaterialTheme.colorScheme.primary
        ConnectionState.OFFLINE -> MaterialTheme.colorScheme.error
        ConnectionState.UNPAIRED, ConnectionState.CHECKING -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = onManage,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Text(
                stringResource(when (state) {
                    ConnectionState.CONNECTED -> R.string.pc_status_connected
                    ConnectionState.OFFLINE -> R.string.pc_status_offline
                    ConnectionState.UNPAIRED -> R.string.pc_status_unpaired
                    ConnectionState.CHECKING -> R.string.pc_status_checking
                }),
                style = MaterialTheme.typography.labelLarge,
                color = color,
            )
            Text(
                stringResource(if (paired) R.string.pc_status_manage else R.string.pc_status_connect),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

/** The badge's live states; an unpaired device is a distinct, actionable state. */
private enum class ConnectionState { CONNECTED, OFFLINE, UNPAIRED, CHECKING }
