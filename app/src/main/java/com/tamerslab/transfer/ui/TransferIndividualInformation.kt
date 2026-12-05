package com.tamerslab.transfer.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tamerslab.R
import com.tamerslab.di.TamersLabApplication
import com.tamerslab.species.CanonicalSpeciesDto
import com.tamerslab.species.SpeciesAppearanceRepository
import kotlinx.coroutines.CancellationException

@Composable
internal fun rememberTransferArtworkVersion(): Any {
    val app = LocalContext.current.applicationContext as TamersLabApplication
    val choices by remember(app) { app.container.db.speciesCustomizationDao().observeSpriteChoices() }.collectAsStateWithLifecycle(emptyList())
    val mode by app.container.spritePreferenceRepository.preference.collectAsStateWithLifecycle(initialValue = null)
    return mode to choices
}

@Composable
internal fun TransferSpeciesPortrait(species: CanonicalSpeciesDto?, artworkVersion: Any, modifier: Modifier) {
    val app = LocalContext.current.applicationContext as TamersLabApplication
    val appearance = remember(app) { SpeciesAppearanceRepository(app.container.db, app.container.dotSpriteLibrary,
        { app.container.spritePreferenceRepository.current }) }
    val portrait by produceState<Bitmap?>(null, species?.id, artworkVersion) {
        value = null
        val id = species?.id ?: return@produceState
        try { value = appearance.portrait(id) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { value = null }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (portrait != null) Image(requireNotNull(portrait).asImageBitmap(), contentDescription = null,
            modifier = Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
        else Icon(Icons.Default.HelpOutline, stringResource(R.string.transfer_species_unresolved),
            modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun TransferIndividualTile(nickname: String, level: Int?, species: CanonicalSpeciesDto?, artworkVersion: Any,
    onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TransferIdleSprite(species, artworkVersion, 64.dp)
            Text(nickname.ifBlank { species?.name ?: stringResource(R.string.transfer_unnamed_record) },
                style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            species?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            level?.let { Text(stringResource(R.string.transfer_workspace_level, it), style = MaterialTheme.typography.bodySmall) }
        }
    }
}
