package com.tamerslab.transfer.ui.vpet

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tamerslab.R
import com.tamerslab.components.VitalButton
import com.tamerslab.components.VitalButtonStyle
import com.tamerslab.domain.vpet.VpetWriteCandidate
import com.tamerslab.transfer.ui.TransferEmptySlot
import com.tamerslab.transfer.ui.TransferIdleSprite
import com.tamerslab.transfer.ui.TransferSpeciesPortrait
import com.tamerslab.transfer.ui.TransferWidePlate
import com.tamerslab.ui.theme.SurfaceStroke
import com.tamerslab.ui.theme.TextPrimaryOnDark
import com.tamerslab.ui.theme.TextSecondaryOnDark
import com.tamerslab.ui.theme.VitalCyan
import java.util.Date

/**
 * Collection tab: every Digimon imported from a V-Pet, shown like the other transfer origins.
 *
 * Cards are the same cells the game workspaces use, grouped by the device model they were read
 * from: that is the NacaStorage idea (upload a partner, keep its device provenance, browse the
 * collection) applied to the transfer workspace grammar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VpetCollectionTab(
    entries: List<VpetCollectionEntry>?,
    deviceFilter: String?,
    onDeviceFilter: (String?) -> Unit,
    onRead: () -> Unit,
    connected: Boolean,
    onInspect: (VpetCollectionEntry) -> Unit,
    artworkVersion: Any,
    modifier: Modifier = Modifier,
) {
    if (entries == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    val deviceCounts = remember(entries) {
        entries.groupingBy { it.candidate.profile.sourceModelLabel }.eachCount()
    }
    val visible = remember(entries, deviceFilter) {
        if (deviceFilter == null) entries
        else entries.filter { it.candidate.profile.sourceModelLabel == deviceFilter }
    }
    val speciesCount = remember(entries) {
        entries.mapNotNull { it.species?.id }.distinct().size
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "vpet-read-action", span = { GridItemSpan(3) }) {
            TransferWidePlate(
                title = stringResource(R.string.vpet_collection_read_action),
                status = stringResource(
                    if (connected) R.string.vpet_collection_read_hint
                    else R.string.vpet_collection_read_connect_first
                ),
                onClick = onRead,
                leading = { androidx.compose.material3.Icon(Icons.Default.Build, null, Modifier.size(24.dp)) },
            )
        }
        item(key = "vpet-collection-summary", span = { GridItemSpan(3) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(
                        R.string.vpet_collection_summary,
                        entries.size,
                        speciesCount,
                        deviceCounts.size,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimaryOnDark,
                )
                if (entries.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = deviceFilter == null,
                            onClick = { onDeviceFilter(null) },
                            label = {
                                Text(
                                    stringResource(
                                        R.string.vpet_collection_filter_all,
                                        entries.size,
                                    )
                                )
                            },
                        )
                        deviceCounts.entries
                            .sortedBy { it.key.lowercase() }
                            .forEach { (model, count) ->
                                FilterChip(
                                    selected = deviceFilter == model,
                                    onClick = { onDeviceFilter(model) },
                                    label = { Text("$model · $count") },
                                )
                            }
                    }
                }
            }
        }
        if (entries.isEmpty()) {
            item(key = "vpet-collection-empty", span = { GridItemSpan(3) }) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.vpet_collection_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimaryOnDark,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.vpet_collection_empty_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondaryOnDark,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else if (visible.isEmpty()) {
            item(key = "vpet-collection-no-match", span = { GridItemSpan(3) }) {
                Text(
                    text = stringResource(R.string.vpet_collection_no_match),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondaryOnDark,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                )
            }
        } else {
            items(visible, key = { it.candidate.individualId }) { entry ->
                VpetCollectionCard(entry, artworkVersion) { onInspect(entry) }
            }
            val placeholders = if (visible.size < 12) 12 - visible.size
            else (3 - visible.size % 3) % 3
            items(placeholders, key = { "vpet-empty-$it" }) { TransferEmptySlot() }
        }
    }
}

/** One uploaded Digimon: device artwork as the hero, decoded name and V-Pet stage underneath. */
@Composable
private fun VpetCollectionCard(
    entry: VpetCollectionEntry,
    artworkVersion: Any,
    onClick: () -> Unit,
) {
    val profile = entry.candidate.profile
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, SurfaceStroke),
        modifier = Modifier.fillMaxWidth().height(158.dp),
    ) {
        Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center,
            ) {
                TransferIdleSprite(entry.species, artworkVersion, 92.dp)
            }
            Box(Modifier.fillMaxWidth().height(28.dp).padding(top = 3.dp)) {
                Text(
                    text = entry.candidate.displayName,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(Modifier.fillMaxWidth().height(16.dp)) {
                Text(
                    text = vpetStageLabel(profile.stage),
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    fontSize = 11.sp,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * Full provenance card for one uploaded Digimon: what the device reported at read time and the
 * one direct action this origin has, sending the partner back to a connected V-Pet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VpetInspectorSheet(
    entry: VpetCollectionEntry,
    artworkVersion: Any,
    connected: Boolean,
    canWrite: Boolean,
    onSendToVpet: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val profile = entry.candidate.profile
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showHex by rememberSaveable(profile.individualId) { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    Modifier.size(96.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(6.dp),
                ) {
                    TransferSpeciesPortrait(entry.species, artworkVersion, Modifier.fillMaxSize())
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = entry.candidate.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimaryOnDark,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = entry.species?.name
                            ?: stringResource(R.string.vpet_inspector_unresolved),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondaryOnDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = vpetStageLabel(profile.stage),
                        style = MaterialTheme.typography.bodySmall,
                        color = VitalCyan,
                    )
                }
            }
            HorizontalDivider()
            VpetFactRow(
                stringResource(R.string.vpet_result_model),
                profile.sourceModelLabel,
            )
            VpetFactRow(
                stringResource(R.string.vpet_result_version),
                profile.sourceVersion.toString(),
            )
            VpetFactRow(
                stringResource(R.string.vpet_result_index),
                profile.sourceIndex.toString(),
            )
            VpetFactRow(
                stringResource(R.string.vpet_result_stage),
                vpetStageLabel(profile.stage),
            )
            VpetFactRow(
                stringResource(R.string.vpet_result_attribute),
                vpetAttributeLabel(profile.attribute),
            )
            VpetFactRow(
                stringResource(R.string.vpet_result_power),
                profile.power?.toString() ?: stringResource(R.string.vpet_result_unknown),
            )
            VpetFactRow(
                stringResource(R.string.vpet_inspector_read_at),
                formatVpetReadDate(context, profile.readAtMillis),
            )
            TextButton(onClick = { showHex = !showHex }) {
                Text(
                    stringResource(
                        if (showHex) R.string.vpet_result_hex_hide
                        else R.string.vpet_result_hex_show
                    )
                )
            }
            if (showHex) {
                Text(
                    text = profile.payloadHex.ifBlank {
                        stringResource(R.string.vpet_result_unknown)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = TextSecondaryOnDark,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (canWrite) {
                VitalButton(
                    onClick = onSendToVpet,
                    enabled = connected,
                    style = VitalButtonStyle.PRIMARY,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.vpet_write_send))
                }
                Text(
                    text = stringResource(
                        if (connected) R.string.vpet_write_experimental
                        else R.string.vpet_write_requires_connection
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondaryOnDark,
                )
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.transfer_close))
            }
        }
    }
}

@Composable
private fun VpetFactRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondaryOnDark,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimaryOnDark,
        )
    }
}

private fun formatVpetReadDate(context: android.content.Context, readAtMillis: Long): String {
    val date = Date(readAtMillis)
    val datePart = DateFormat.getMediumDateFormat(context).format(date)
    val timePart = DateFormat.getTimeFormat(context).format(date)
    return "$datePart $timePart"
}
