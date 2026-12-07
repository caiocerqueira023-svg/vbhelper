package com.tamerslab.transfer.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tamerslab.R
import com.tamerslab.components.CharacterEntry
import com.tamerslab.components.VitalButton
import com.tamerslab.components.VitalButtonStyle
import com.tamerslab.di.TamersLabApplication
import com.tamerslab.transfer.data.gameSave.NativeArchiveView
import com.tamerslab.transfer.data.gameSave.NativeSpeciesPresentationRepository
import com.tamerslab.transfer.data.gameSave.AwayNativeRecord
import com.tamerslab.transfer.data.gameSave.NdsStorySpeciesTables
import com.tamerslab.species.CanonicalSpeciesDto
import com.tamerslab.ui.theme.SurfaceStroke
import com.tamerslab.utils.BitmapData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun archiveSpecies(archive: NativeArchiveView): CanonicalSpeciesDto? {
    val app = LocalContext.current.applicationContext as TamersLabApplication
    val repository = remember(app) { NativeSpeciesPresentationRepository(app.container.db, app.container.dotSpriteLibrary,
        NdsStorySpeciesTables.load(app)) }
    val species by produceState<CanonicalSpeciesDto?>(null, archive.snapshot.id) {
        try { value = repository.archive(archive.snapshot.id, archive.record) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { value = null }
    }
    return species
}

@Composable
internal fun NativeArchiveStorageTile(archive: NativeArchiveView, onClick: () -> Unit) {
    TransferIndividualTile(archive.nickname?.takeIf(String::isNotBlank) ?: archive.record?.storedName.orEmpty(),
        null, archiveSpecies(archive), rememberTransferArtworkVersion(), onClick)
}

/** Decoded Dot frames for native away/story tiles; prefetched once per screen so scrolling never waits. */
internal object AwaySpriteFrames {
    private val frames = object : android.util.LruCache<String, List<BitmapData>>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: List<BitmapData>) =
            value.sumOf { it.bitmap.size }.coerceAtLeast(1)
    }

    fun get(setId: String): List<BitmapData>? = frames.get(setId)

    fun put(setId: String, value: List<BitmapData>) {
        if (value.isNotEmpty()) frames.put(setId, value)
    }
}

private fun dotSetId(app: TamersLabApplication, speciesId: String): String? =
    app.container.dotSpriteLibrary.catalogBlocking().speciesById[speciesId]?.dotSprites?.defaultSetId

/** Loads one away portrait into [AwaySpriteFrames]; the Storage screen calls this for the whole list. */
internal suspend fun preloadAwaySpriteFrames(app: TamersLabApplication, speciesId: String) {
    val setId = withContext(Dispatchers.IO) { dotSetId(app, speciesId) } ?: return
    if (AwaySpriteFrames.get(setId) != null) return
    withContext(Dispatchers.IO) {
        val sprite = runCatching { app.container.dotSpriteLibrary.sprite(setId) }.getOrNull() ?: return@withContext
        AwaySpriteFrames.put(setId, listOf(
            BitmapData(sprite.spriteIdle1, sprite.width, sprite.height),
            BitmapData(sprite.spriteIdle2, sprite.width, sprite.height),
        ))
    }
}

@Composable
internal fun AwayNativeRecordTile(record: AwayNativeRecord, onClick: () -> Unit) {
    val app = LocalContext.current.applicationContext as TamersLabApplication
    // Two idle frames keep the same living portrait the Storage grid uses; native records have no
    // app vitals, so the ring reads the story level instead.
    val setId = remember(record.species?.id) { record.species?.id?.let { dotSetId(app, it) } }
    val cached = remember(setId) { setId?.let(AwaySpriteFrames::get) }
    val frames by produceState(cached.orEmpty(), setId) {
        if (value.isNotEmpty()) return@produceState
        val speciesId = record.species?.id ?: return@produceState
        preloadAwaySpriteFrames(app, speciesId)
        value = setId?.let(AwaySpriteFrames::get).orEmpty()
    }
    if (frames.isNotEmpty()) {
        CharacterEntry(
            icon = frames.first(),
            idleFrame2 = frames.getOrNull(1),
            animationKey = record.recordKey,
            vitalPoints = record.level?.let { (it * 100).coerceIn(0, 9_999) },
            iconDescription = record.name,
            shape = androidx.compose.ui.graphics.RectangleShape,
            fitSpriteToBounds = true,
            onClick = onClick,
        )
    } else {
        Surface(onClick = onClick, shape = androidx.compose.ui.graphics.RectangleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceStroke),
            modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.HelpOutline, stringResource(R.string.transfer_species_unresolved),
                    modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun AwayNativeRecordInformation(record: AwayNativeRecord, onViewInTransfer: () -> Unit, onDismiss: () -> Unit) {
    AwayDigimonInformation(
        name = record.name,
        species = record.species,
        detail = stringResource(R.string.storage_away_native_info, record.sourceLabel),
        onViewInTransfer = onViewInTransfer,
        onDismiss = onDismiss,
    )
}

/** One card for every away Digimon; the primary action lands on the record in its own save. */
@Composable
internal fun AwayDigimonInformation(
    name: String,
    species: CanonicalSpeciesDto?,
    detail: String,
    onViewInTransfer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val version = rememberTransferArtworkVersion()
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(name) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TransferSpeciesPortrait(species, version, Modifier.fillMaxWidth().height(120.dp))
            species?.let { Text(it.name, style = MaterialTheme.typography.titleMedium) }
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        } },
        confirmButton = { VitalButton(onClick = onViewInTransfer, style = VitalButtonStyle.PRIMARY) {
            Text(stringResource(R.string.storage_away_view_in_transfer))
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.transfer_close)) } })
}

@Composable
internal fun NativeArchiveStorageInformation(archive: NativeArchiveView, onMoveToGame: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val species = archiveSpecies(archive)
    val version = rememberTransferArtworkVersion()
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(archive.nickname?.takeIf(String::isNotBlank) ?: archive.record?.storedName.orEmpty()) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TransferSpeciesPortrait(species, version, Modifier.fillMaxWidth().height(120.dp))
            species?.let { Text(it.name, style = MaterialTheme.typography.titleMedium) }
            Text(stringResource(R.string.storage_retained_partner_info), style = MaterialTheme.typography.bodyMedium)
        } },
        confirmButton = {
            if (onMoveToGame != null) VitalButton(onClick = onMoveToGame, style = VitalButtonStyle.PRIMARY) {
                Text(stringResource(R.string.transfer_move_to_game))
            } else TextButton(onClick = onDismiss) { Text(stringResource(R.string.transfer_close)) }
        },
        dismissButton = if (onMoveToGame != null) {
            { TextButton(onClick = onDismiss) { Text(stringResource(R.string.transfer_close)) } }
        } else null)
}

/** Storage tiles consume 16-bit R5G6B5 sprites; alpha-0 pixels use the green transparency key. */
private fun android.graphics.Bitmap.toSpriteData(): BitmapData {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    val bytes = ByteArray(pixels.size * 2)
    for (index in pixels.indices) {
        val pixel = pixels[index]
        val transparent = (pixel ushr 24) and 0xFF == 0
        val red = if (transparent) 0 else ((pixel ushr 19) and 0x1F)
        val green = if (transparent) 0x3F else ((pixel ushr 10) and 0x3F)
        val blue = if (transparent) 0 else (pixel ushr 3) and 0x1F
        val packed = (red shl 11) or (green shl 5) or blue
        bytes[index * 2] = (packed and 0xFF).toByte()
        bytes[index * 2 + 1] = (packed ushr 8).toByte()
    }
    return BitmapData(bytes, width, height)
}
