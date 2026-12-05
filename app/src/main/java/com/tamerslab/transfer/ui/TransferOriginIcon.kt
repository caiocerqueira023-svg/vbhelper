package com.tamerslab.transfer.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.tamerslab.navigation.TransferGame
import com.tamerslab.transfer.data.gameSave.NdsLauncherIconRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Bundled placeholder game art for titles whose Switch banner cannot be extracted from a ROM the
 * user linked (PC/console saves do not carry the NDS menu banner). These are official Nintendo
 * Switch square store images used as placeholders only; they are not parsed from the user's game.
 */
internal object TransferGamePlaceholderArt {
    private val assets = mapOf(
        TransferGame.TIME_STRANGER to "game_icons/time_stranger_switch.jpg",
        TransferGame.CYBER_SLEUTH to "game_icons/cyber_sleuth_switch.jpg",
    )

    fun assetFor(game: TransferGame): String? = assets[game]
}

@Composable
internal fun TransferOriginIcon(game: TransferGame, modifier: Modifier = Modifier, revision: Int = 0) {
    val context = LocalContext.current
    val repository = remember(context) { NdsLauncherIconRepository(context) }
    val placeholder = TransferGamePlaceholderArt.assetFor(game)
    val icon by produceState<Bitmap?>(null, game, revision, placeholder) {
        value = if (placeholder != null) {
            withContext(Dispatchers.IO) {
                runCatching { context.assets.open(placeholder).use(BitmapFactory::decodeStream) }.getOrNull()
            }
        } else repository.icon(game)
    }
    val bitmap = icon
    if (bitmap != null) {
        Image(requireNotNull(bitmap).asImageBitmap(), null, modifier,
            contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
    } else Icon(Icons.Default.VideogameAsset, contentDescription = null, modifier = modifier)
}
