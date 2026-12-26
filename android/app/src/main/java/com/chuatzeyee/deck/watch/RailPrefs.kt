package com.chuatzeyee.deck.watch

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.chuatzeyee.deck.data.resetOnCorruption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.railDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "deck_rail",
    corruptionHandler = resetOnCorruption { Log.w("Deck", "Rail settings unreadable - reset to defaults", it) },
)
private val AUTO_HIDE_KEY = booleanPreferencesKey("auto_hide_while_typing")
private val VISIBLE_KEY = booleanPreferencesKey("rail_visible")

/**
 * Persists the hideable session rail's own two bits of state (rail-hide brief #6): the "Hide list
 * while typing" setting (default ON, the session menu's [com.chuatzeyee.deck.ui.DeckToggleRow])
 * and the rail's last shown/hidden state (default visible) - same DataStore + corruption-handler
 * pattern as [WatchPrefs].
 */
class RailPrefs(context: Context) {
    private val store = context.railDataStore

    val autoHideEnabled: Flow<Boolean> = store.data.map { prefs -> prefs[AUTO_HIDE_KEY] ?: true }

    suspend fun setAutoHideEnabled(value: Boolean) {
        store.edit { prefs -> prefs[AUTO_HIDE_KEY] = value }
    }

    val visible: Flow<Boolean> = store.data.map { prefs -> prefs[VISIBLE_KEY] ?: true }

    suspend fun setVisible(value: Boolean) {
        store.edit { prefs -> prefs[VISIBLE_KEY] = value }
    }
}
