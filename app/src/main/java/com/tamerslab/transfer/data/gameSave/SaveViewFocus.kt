package com.tamerslab.transfer.data.gameSave

import android.content.Context

/**
 * Remembers which linked save of each game the owner opened last. The Away listing keeps one save
 * per game so duplicated native records never pile up; recency is only the fallback when the
 * owner has not opened any of that game's saves yet.
 */
class SaveViewFocus(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("app_preferences", Context.MODE_PRIVATE)

    fun lastViewed(gameId: String): String? =
        preferences.getString(key(gameId), null)?.takeIf(String::isNotBlank)

    fun markViewed(gameId: String, sourceId: String) {
        if (gameId.isBlank() || sourceId.isBlank()) return
        preferences.edit().putString(key(gameId), sourceId).apply()
    }

    private fun key(gameId: String) = "linked_save_last_viewed_$gameId"
}
