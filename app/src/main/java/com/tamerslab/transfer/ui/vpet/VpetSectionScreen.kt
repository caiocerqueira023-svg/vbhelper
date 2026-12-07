package com.tamerslab.transfer.ui.vpet

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tamerslab.R
import com.tamerslab.components.TopBanner
import com.tamerslab.components.rememberDebugSettings
import com.tamerslab.components.showAppFeedback
import com.tamerslab.di.TamersLabApplication
import com.tamerslab.domain.vpet.VpetImportOutcome
import com.tamerslab.domain.vpet.VpetPendingRead
import com.tamerslab.domain.vpet.VpetWriteCandidate
import com.tamerslab.species.CanonicalSpeciesDto
import com.tamerslab.transfer.ui.rememberTransferArtworkVersion
import com.tamerslab.ui.theme.SurfaceStroke
import com.tamerslab.ui.theme.TextPrimaryOnDark
import com.tamerslab.ui.theme.TextSecondaryOnDark
import com.tamerslab.ui.theme.VitalCyan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOG_TAG = "VpetSection"

/** One imported partner plus the canonical species resolved for its artwork. */
internal data class VpetCollectionEntry(
    val candidate: VpetWriteCandidate,
    val species: CanonicalSpeciesDto?,
)

/** Workspace tabs of the V-Pet origin, mirroring the game transfer workspaces. */
internal enum class VpetTab(val shortLabel: Int) {
    COLLECTION(R.string.vpet_tab_collection_short),
    PENDING(R.string.vpet_tab_pending_short),
    DEVICE(R.string.vpet_tab_device_short),
}

/**
 * V-Pet origin workspace (NacaStorage-shaped): a collection of uploaded partners, the reads that
 * still need a species, and the device tab where the adapter and the read live.
 *
 * The library keeps the same grammar as the game origins — identity bar, scope tabs, a grid of
 * cards, and an inspector sheet per individual — so switching between a game save and a V-Pet
 * no longer feels like switching applications.
 */
@Composable
fun VpetSectionScreen(
    initialCharacterId: Long? = null,
    showHeader: Boolean = false,
) {
    val context = LocalContext.current
    val application = context.applicationContext as TamersLabApplication
    val preferences = remember(context) { VpetPreferences(context) }
    val scope = rememberCoroutineScope()
    val coordinator = remember(preferences) {
        VpetReadCoordinator(context.applicationContext, scope, preferences)
    }
    DisposableEffect(coordinator) {
        onDispose { coordinator.close() }
    }
    val repository = remember(application) { application.container.vpetRepository }
    val pendingReadsFlow = remember(repository) { repository.pendingReads }
    val pendingReads by pendingReadsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var importing by remember { mutableStateOf(false) }
    var pendingFromResult by remember { mutableStateOf<VpetPendingRead?>(null) }
    var mappingPending by remember { mutableStateOf<VpetPendingRead?>(null) }
    var discardingPending by remember { mutableStateOf<VpetPendingRead?>(null) }
    var logExpanded by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(VpetTab.COLLECTION) }
    var collection by remember { mutableStateOf<List<VpetCollectionEntry>?>(null) }
    var collectionToken by remember { mutableIntStateOf(0) }
    var deviceFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var inspecting by remember { mutableStateOf<VpetCollectionEntry?>(null) }
    var writeCandidateId by rememberSaveable { mutableStateOf<String?>(null) }
    val artworkVersion = rememberTransferArtworkVersion()
    val debugEnabled = rememberDebugSettings().enabled

    LaunchedEffect(collectionToken, pendingReads) {
        collection = withContext(Dispatchers.IO) {
            try {
                val catalog = application.container.speciesRepository.getCanonicalCatalog()
                repository.writeCandidates().map { candidate ->
                    val decoded = candidate.profile.decodedName
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                    // Prefer the individual's permanent species reference: a manually mapped
                    // pending read keeps its original (unknown) decoded name in the profile.
                    val bound = application.container.db.digimonIndividualDao()
                        .getIndividual(candidate.individualId)
                        ?.speciesName
                        ?.takeIf { it.isNotBlank() }
                    VpetCollectionEntry(
                        candidate = candidate,
                        species = (bound ?: decoded)?.let { name -> catalog?.resolve(name) },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(LOG_TAG, "V-Pet collection could not be loaded", failure)
                emptyList()
            }
        }
    }

    val importCurrentRead: () -> Unit = {
        val result = coordinator.result
        if (result != null && !importing) {
            importing = true
            pendingFromResult = null
            val snapshot = coordinator.snapshotFor(result)
            scope.launch {
                try {
                    when (val outcome = withContext(Dispatchers.IO) { repository.import(snapshot) }) {
                        is VpetImportOutcome.Imported -> {
                            coordinator.clearResult()
                            collectionToken++
                            tab = VpetTab.COLLECTION
                            context.showAppFeedback(
                                R.string.vpet_import_success,
                                outcome.speciesName ?: snapshot.name ?: snapshot.modelLabel,
                            )
                        }
                        is VpetImportOutcome.Pending -> {
                            pendingFromResult = outcome.pending
                            context.showAppFeedback(R.string.vpet_import_pending)
                        }
                        is VpetImportOutcome.InvalidRead ->
                            context.showAppFeedback(R.string.vpet_import_invalid_read, outcome.message)
                        is VpetImportOutcome.Failed ->
                            context.showAppFeedback(R.string.vpet_import_failed, outcome.message)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.e(LOG_TAG, "V-Pet read import failed", failure)
                    context.showAppFeedback(R.string.vpet_import_failed_generic)
                } finally {
                    importing = false
                }
            }
        }
    }

    val handleMapped: (VpetPendingRead, VpetImportOutcome) -> Unit = { pending, outcome ->
        when (outcome) {
            is VpetImportOutcome.Imported -> {
                if (pendingFromResult?.id == pending.id) {
                    pendingFromResult = null
                    coordinator.clearResult()
                }
                collectionToken++
                context.showAppFeedback(
                    R.string.vpet_map_success,
                    outcome.speciesName ?: pending.snapshot.name ?: pending.snapshot.modelLabel,
                )
            }
            is VpetImportOutcome.Pending -> {
                if (pendingFromResult?.id == outcome.pending.id) {
                    pendingFromResult = outcome.pending
                }
                context.showAppFeedback(R.string.vpet_import_pending)
            }
            is VpetImportOutcome.InvalidRead ->
                context.showAppFeedback(R.string.vpet_map_invalid_read)
            is VpetImportOutcome.Failed ->
                context.showAppFeedback(R.string.vpet_map_failed, outcome.message)
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (showHeader) {
            TopBanner(text = stringResource(R.string.vpet_title))
        }
        VpetSourceBar(
            connected = coordinator.isConnected,
            transportLabel = coordinator.connectedTransport?.let { vpetTransportLabel(it) },
            modelLabel = coordinator.selectedModel.displayName,
            storedCount = collection?.size,
            onAction = { tab = VpetTab.DEVICE },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        VpetTabRow(
            selected = tab,
            collectionCount = collection?.size,
            pendingCount = pendingReads.size,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                VpetTab.COLLECTION -> VpetCollectionTab(
                    entries = collection,
                    deviceFilter = deviceFilter,
                    onDeviceFilter = { deviceFilter = it },
                    onRead = { tab = VpetTab.DEVICE },
                    connected = coordinator.isConnected,
                    onInspect = { inspecting = it },
                    artworkVersion = artworkVersion,
                )
                VpetTab.PENDING -> VpetPendingTab(
                    pendingReads = pendingReads,
                    onMap = { mappingPending = it },
                    onDiscard = { discardingPending = it },
                )
                VpetTab.DEVICE -> VpetDeviceTab(
                    coordinator = coordinator,
                    importing = importing,
                    pendingFromResult = pendingFromResult,
                    logExpanded = logExpanded,
                    onToggleLog = { logExpanded = !logExpanded },
                    onImport = importCurrentRead,
                    onMapResultPending = { pendingFromResult?.let { mappingPending = it } },
                    onDiscardResultPending = { pendingFromResult?.let { discardingPending = it } },
                    onDismissResult = {
                        pendingFromResult = null
                        coordinator.clearResult()
                    },
                    writeCandidateId = writeCandidateId,
                )
            }
        }
    }

    inspecting?.let { entry ->
        VpetInspectorSheet(
            entry = entry,
            artworkVersion = artworkVersion,
            connected = coordinator.isConnected,
            canWrite = debugEnabled,
            onSendToVpet = {
                writeCandidateId = entry.candidate.individualId
                inspecting = null
                tab = VpetTab.DEVICE
            },
            onDismiss = { inspecting = null },
        )
    }
    mappingPending?.let { pending ->
        VpetSpeciesMappingDialog(
            pending = pending,
            onDismiss = { mappingPending = null },
            onMapped = { outcome ->
                mappingPending = null
                handleMapped(pending, outcome)
            },
        )
    }
    discardingPending?.let { pending ->
        VpetDiscardPendingDialog(
            pending = pending,
            onDismiss = { discardingPending = null },
            onDiscarded = {
                discardingPending = null
                if (pendingFromResult?.id == pending.id) {
                    pendingFromResult = null
                    coordinator.clearResult()
                }
                context.showAppFeedback(R.string.vpet_discard_success)
            },
        )
    }
}

/** Source identity bar: the device that is physically attached, plus the collection size. */
@Composable
private fun VpetSourceBar(
    connected: Boolean,
    transportLabel: String?,
    modelLabel: String,
    storedCount: Int?,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, SurfaceStroke),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Build, null, Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.vpet_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimaryOnDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (connected && transportLabel != null) {
                        stringResource(R.string.vpet_source_connected, transportLabel, modelLabel)
                    } else {
                        stringResource(R.string.vpet_source_idle)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (connected) VitalCyan else TextSecondaryOnDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                storedCount?.let { count ->
                    Text(
                        text = stringResource(R.string.vpet_source_stored, count),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondaryOnDark,
                        maxLines = 1,
                    )
                }
            }
            TextButton(onClick = onAction) {
                Text(
                    stringResource(
                        if (connected) R.string.vpet_source_read else R.string.vpet_source_connect
                    )
                )
            }
        }
    }
}

/** Workspace scope tabs: Collection, Pending and the hardware Device tab. */
@Composable
private fun VpetTabRow(
    selected: VpetTab,
    collectionCount: Int?,
    pendingCount: Int,
    onSelect: (VpetTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VpetTab.entries.forEach { option ->
            val active = option == selected
            val count = when (option) {
                VpetTab.COLLECTION -> collectionCount
                VpetTab.PENDING -> pendingCount
                VpetTab.DEVICE -> null
            }
            Surface(
                onClick = { onSelect(option) },
                shape = MaterialTheme.shapes.small,
                color = if (active) VitalCyan.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (active) VitalCyan else SurfaceStroke,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = stringResource(option.shortLabel),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) VitalCyan else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = count?.toString().orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) VitalCyan.copy(alpha = 0.85f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Pending reads: decoded data waiting for a species match, kept out of the collection. */
@Composable
private fun VpetPendingTab(
    pendingReads: List<VpetPendingRead>,
    onMap: (VpetPendingRead) -> Unit,
    onDiscard: (VpetPendingRead) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "vpet-pending-header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                VpetPendingReadsHeader(pendingReads.size)
                VpetPendingReadsHint()
            }
        }
        if (pendingReads.isEmpty()) {
            item(key = "vpet-pending-empty") { VpetPendingReadsEmpty() }
        } else {
            items(pendingReads, key = { it.id }) { pending ->
                VpetPendingReadRow(
                    pending = pending,
                    onMap = { onMap(pending) },
                    onDiscard = { onDiscard(pending) },
                )
            }
        }
    }
}
