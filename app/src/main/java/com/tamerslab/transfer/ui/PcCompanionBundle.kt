package com.tamerslab.transfer.ui

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The PC companion distribution shipped inside the APK; the phone never needs to download it. */
object PcCompanionBundle {
    const val ASSET = "pc-companion/pc-save-companion.zip"

    suspend fun save(context: Context, destination: Uri) = withContext(Dispatchers.IO) {
        context.assets.open(ASSET).use { input ->
            requireNotNull(context.contentResolver.openOutputStream(destination, "w")) {
                "Could not open the selected destination"
            }.use { output -> input.copyTo(output) }
        }
    }
}
