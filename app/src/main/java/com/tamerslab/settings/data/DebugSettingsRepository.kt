package com.tamerslab.settings.data

import android.content.Context
import android.content.SharedPreferences
import com.tamerslab.species.data.DigimonScanPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DebugSettings(
    val enabled: Boolean = false,
    val instantScan: Boolean = false,
    val legacyLlmChat: Boolean = false,
    val freeChatKilled: Boolean = false,
    val farmIsland: DebugFarmIsland = DebugFarmIsland.DEFAULT,
    private val distanceOverride: Boolean = false
) {
    val allowAnyDistance: Boolean get() = enabled && distanceOverride
    val percentagePerDefeat: Int get() = DigimonScanPolicy.perDefeat(enabled, instantScan)

    /** True only when the master debug switch and the legacy chat switch are both on. */
    val legacyLlmEnabled: Boolean get() = enabled && legacyLlmChat

    /**
     * Authored DigiLine Free Talk ships on by default; this Debug switch can only kill it.
     * The build switch and content availability are combined by the container, not here.
     */
    val freeChatAvailable: Boolean get() = !freeChatKilled

    /**
     * TEMPORARY games-research placeholder: the farm-home GLB to render instead of the shipped
     * island, or null for the shipped island. Fail-closed on the master Debug switch so the
     * ordinary build never renders the placeholder art.
     */
    val farmIslandAsset: String? get() = if (enabled) farmIsland.runtimeAsset else null
}

/** One application-owned opt-in. Build debuggability never enables a user-facing tool. */
class DebugSettingsRepository(
    readBoolean: (String, Boolean) -> Boolean,
    private val writeBoolean: (String, Boolean) -> Unit,
    readString: (String, String?) -> String? = { _, fallback -> fallback },
    private val writeString: (String, String?) -> Unit = { _, _ -> }
) {
    constructor(context: Context) : this(context.applicationContext.getSharedPreferences("app_preferences", Context.MODE_PRIVATE))
    private constructor(preferences: SharedPreferences) : this(
        preferences::getBoolean,
        { key, value -> preferences.edit().putBoolean(key, value).apply() },
        { key, fallback -> preferences.getString(key, fallback) },
        { key, value ->
            preferences.edit().apply {
                if (value == null) remove(key) else putString(key, value)
            }.apply()
        }
    )

    private val mutableState = MutableStateFlow(DebugSettings(
        enabled = readBoolean("debug_enabled", false),
        instantScan = readBoolean("debug_instant_digimon_scan", false),
        legacyLlmChat = readBoolean("debug_legacy_llm_chat", false),
        freeChatKilled = readBoolean("debug_free_chat_killed", false),
        farmIsland = DebugFarmIsland.fromPreference(readString("debug_farm_island", null))
    ))
    val state = mutableState.asStateFlow()
    val enabled: Boolean get() = state.value.enabled
    val allowAnyDistance: Boolean get() = state.value.allowAnyDistance
    val legacyLlmEnabled: Boolean get() = state.value.legacyLlmEnabled
    val freeChatAvailable: Boolean get() = state.value.freeChatAvailable
    val farmIsland: DebugFarmIsland get() = state.value.farmIsland

    @Synchronized fun setEnabled(enabled: Boolean) {
        mutableState.value = mutableState.value.copy(
            enabled = enabled,
            distanceOverride = false,
            legacyLlmChat = if (enabled) mutableState.value.legacyLlmChat else false,
            freeChatKilled = if (enabled) mutableState.value.freeChatKilled else false,
            farmIsland = if (enabled) mutableState.value.farmIsland else DebugFarmIsland.DEFAULT
        )
        writeBoolean("debug_enabled", enabled)
        if (!enabled) {
            writeBoolean("debug_legacy_llm_chat", false)
            writeBoolean("debug_free_chat_killed", false)
            // Temporary placeholder: turning Debug off must restore the shipped island, so the
            // choice never survives into a non-debug session.
            writeString("debug_farm_island", null)
        }
    }

    @Synchronized fun setInstantScan(enabled: Boolean) {
        if (!this.enabled) return
        mutableState.value = mutableState.value.copy(instantScan = enabled)
        writeBoolean("debug_instant_digimon_scan", enabled)
    }

    /** Legacy LLM chat is debug-only and sandboxed; it can never run while the master switch is off. */
    @Synchronized fun setLegacyLlmChat(enabled: Boolean) {
        if (!this.enabled) return
        mutableState.value = mutableState.value.copy(legacyLlmChat = enabled)
        writeBoolean("debug_legacy_llm_chat", enabled)
    }

    /**
     * Debug-only kill switch for authored Free Talk. Off by default: free talk stays available
     * until a developer turns this on, and the master debug switch must be on to persist it.
     */
    @Synchronized fun setFreeChatKilled(killed: Boolean) {
        if (!this.enabled) return
        mutableState.value = mutableState.value.copy(freeChatKilled = killed)
        writeBoolean("debug_free_chat_killed", killed)
    }

    /**
     * TEMPORARY games-research placeholder: select one of the Cyber Sleuth DigiFarm island GLBs
     * instead of the shipped island. Requires the master Debug switch; DEFAULT means shipped.
     */
    @Synchronized fun setFarmIsland(island: DebugFarmIsland) {
        if (!this.enabled) return
        mutableState.value = mutableState.value.copy(farmIsland = island)
        writeString("debug_farm_island", if (island == DebugFarmIsland.DEFAULT) null else island.preferenceValue)
    }

    /** Range overrides are session-only and never survive restart or master-switch revocation. */
    @Synchronized fun setAnyDistance(enabled: Boolean) {
        mutableState.value = mutableState.value.copy(distanceOverride = this.enabled && enabled)
    }
}
