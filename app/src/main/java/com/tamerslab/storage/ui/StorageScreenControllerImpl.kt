package com.tamerslab.storage.ui

import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.tamerslab.components.showAppFeedback
import com.tamerslab.farm.FarmWorldPreferences
import com.tamerslab.farm.farmWorldStore
import com.tamerslab.species.PartnerUnavailableException
import com.tamerslab.species.EligibilityReason
import com.tamerslab.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class StorageScreenControllerImpl(
    private val componentActivity: ComponentActivity
): StorageScreenController {
    private val storage = com.tamerslab.di.AppServices.storageRepository
    private val farmPreferences =
        FarmWorldPreferences(componentActivity.farmWorldStore)

    override fun setActive(characterId: Long, announce: Boolean, onCompletion: () -> Unit, onRejected: () -> Unit) {
        componentActivity.lifecycleScope.launch(Dispatchers.IO) {
            try {
                storage.setOnlyActive(characterId)
                // A promoted partner belongs on the island: membership is explicit, but the leader is
                // added to it, so stepping down later cannot make it vanish.
                farmPreferences.updateFarmMembers(
                    favouriteIds = storage.favouriteIds(),
                    add = characterId,
                )
            } catch (unavailable: PartnerUnavailableException) {
                componentActivity.runOnUiThread {
                    componentActivity.showAppFeedback(
                        if (unavailable.reason == EligibilityReason.AWAY) R.string.participation_away_hint
                        else R.string.participation_inactive_hint)
                    onRejected()
                }
                return@launch
            }
            componentActivity.runOnUiThread {
                com.tamerslab.widget.DigimonWidgetProvider
                    .notifyActiveCharacterChanged(componentActivity)
                if (announce) {
                    Toast.makeText(
                        componentActivity,
                        componentActivity.getString(R.string.immersion_active_changed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                onCompletion()
            }
        }
    }

    override fun setFavorite(characterId: Long, isFavorite: Boolean, onCompletion: () -> Unit) {
        componentActivity.lifecycleScope.launch(Dispatchers.IO) {
            storage.setFavorite(characterId, isFavorite)
            componentActivity.runOnUiThread(onCompletion)
        }
    }

    override fun deleteCharacter(characterId: Long, onCompletion: () -> Unit) {
        componentActivity.lifecycleScope.launch(Dispatchers.IO) {
            val individualId = storage.individualId(characterId)
            if (individualId != null &&
                com.tamerslab.di.AppServices.gameImportAcquisition.hasNativeArchive(individualId)) {
                com.tamerslab.di.AppServices.gameImportAcquisition.forgetIndividual(individualId)
            } else {
                storage.delete(characterId)
            }
            componentActivity.runOnUiThread {
                Toast.makeText(
                    componentActivity,
                    componentActivity.getString(R.string.immersion_stored_data_removed),
                    Toast.LENGTH_SHORT
                ).show()
                onCompletion()
            }
        }
    }
}
