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
 * Small live instrument row: one PC pairing is either reachable on the local network or not.
 * Tapping it opens the pairing/setup dialog instead of hiding management in a disconnected screen.
 */
@Composable
internal fun PcConnectionBadge(onManage: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = context.applicationContext as TamersLabApplication
    val lifecycleOwner = LocalLifecycleOwner.current
    var connections by remember { mutableStateOf<List<CompanionConnection>>(emptyList()) }
    var online by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                try {
                    val found = app.container.localCompanion.connections()
                    connections = found
                    online = if (found.isEmpty()) null
                        else app.container.localCompanion.anyReachable(found.map { it.connectionId })
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    online = false
                }
                delay(5_000)
            }
        }
    }
    if (connections.isEmpty()) return
    val color = when (online) {
        true -> MaterialTheme.colorScheme.primary
        false -> MaterialTheme.colorScheme.error
        null -> MaterialTheme.colorScheme.onSurfaceVariant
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
                stringResource(when (online) {
                    true -> R.string.pc_status_connected
                    false -> R.string.pc_status_offline
                    null -> R.string.pc_status_checking
                }),
                style = MaterialTheme.typography.labelLarge,
                color = color,
            )
            Text(
                stringResource(R.string.pc_status_manage),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
            )
        }
    }
}
