package com.deflix.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.deflix.app.data.model.SearchHistoryItem
import com.deflix.app.data.model.WatchHistory
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "deflix_prefs")

class PreferencesManager(private val context: Context) {
    private val gson = Gson()

    companion object {
        val DOMAIN_KEY = stringPreferencesKey("base_domain")
        val SEARCH_HISTORY_KEY = stringPreferencesKey("search_history")
        val WATCH_HISTORY_KEY = stringPreferencesKey("watch_history")
        val LAST_EPISODE_KEY = stringPreferencesKey("last_episode")
        val AUTO_NEXT_KEY = stringPreferencesKey("auto_next")

        const val DEFAULT_DOMAIN = "drakorindo69.kita.baby"
    }

    val domain: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[DOMAIN_KEY] ?: DEFAULT_DOMAIN
    }

    suspend fun setDomain(domain: String) {
        context.dataStore.edit { prefs ->
            prefs[DOMAIN_KEY] = domain
        }
    }

    suspend fun resetDomain() {
        context.dataStore.edit { prefs ->
            prefs.remove(DOMAIN_KEY)
        }
    }

    suspend fun getBaseUrl(): String {
        val d = domain.first()
        return "https://$d"
    }

    suspend fun getSearchHistory(): List<SearchHistoryItem> {
        val prefs = context.dataStore.data.first()
        val json = prefs[SEARCH_HISTORY_KEY] ?: return emptyList()
        val type = object : TypeToken<List<SearchHistoryItem>>() {}.type
        return gson.fromJson(json, type)
    }

    suspend fun addSearchHistory(query: String) {
        val history = getSearchHistory().toMutableList()
        history.removeAll { it.query.equals(query, ignoreCase = true) }
        history.add(0, SearchHistoryItem(query))
        if (history.size > 20) history.removeAt(history.lastIndex)
        context.dataStore.edit { prefs ->
            prefs[SEARCH_HISTORY_KEY] = gson.toJson(history)
        }
    }

    suspend fun removeSearchHistory(query: String) {
        val history = getSearchHistory().toMutableList()
        history.removeAll { it.query.equals(query, ignoreCase = true) }
        context.dataStore.edit { prefs ->
            prefs[SEARCH_HISTORY_KEY] = gson.toJson(history)
        }
    }

    suspend fun clearSearchHistory() {
        context.dataStore.edit { prefs ->
            prefs.remove(SEARCH_HISTORY_KEY)
        }
    }

    suspend fun getWatchHistory(): List<WatchHistory> {
        val prefs = context.dataStore.data.first()
        val json = prefs[WATCH_HISTORY_KEY] ?: return emptyList()
        val type = object : TypeToken<List<WatchHistory>>() {}.type
        return gson.fromJson(json, type)
    }

    suspend fun addWatchHistory(watch: WatchHistory) {
        val history = getWatchHistory().toMutableList()
        history.removeAll { it.detailUrl == watch.detailUrl && it.episodeNumber == watch.episodeNumber }
        history.add(0, watch)
        if (history.size > 50) history.removeAt(history.lastIndex)
        context.dataStore.edit { prefs ->
            prefs[WATCH_HISTORY_KEY] = gson.toJson(history)
        }
    }

    suspend fun updateWatchPosition(detailUrl: String, episodeNumber: String, position: Long, duration: Long) {
        val history = getWatchHistory().toMutableList()
        val index = history.indexOfFirst { it.detailUrl == detailUrl && it.episodeNumber == episodeNumber }
        if (index >= 0) {
            history[index] = history[index].copy(currentPosition = position, duration = duration)
            context.dataStore.edit { prefs ->
                prefs[WATCH_HISTORY_KEY] = gson.toJson(history)
            }
        }
    }

    suspend fun getWatchHistoryItem(detailUrl: String): WatchHistory? {
        return getWatchHistory().find { it.detailUrl == detailUrl }
    }

    suspend fun clearWatchHistory() {
        context.dataStore.edit { prefs ->
            prefs.remove(WATCH_HISTORY_KEY)
        }
    }

    suspend fun setLastEpisode(detailUrl: String, episodeNumber: String) {
        context.dataStore.edit { prefs ->
            prefs[LAST_EPISODE_KEY] = "$detailUrl|$episodeNumber"
        }
    }

    suspend fun getLastEpisode(): Pair<String, String>? {
        val prefs = context.dataStore.data.first()
        val val_ = prefs[LAST_EPISODE_KEY] ?: return null
        val parts = val_.split("|")
        if (parts.size == 2) return parts[0] to parts[1]
        return null
    }

    suspend fun getAutoNext(): Boolean {
        val prefs = context.dataStore.data.first()
        return prefs[AUTO_NEXT_KEY] != "false"
    }

    suspend fun setAutoNext(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[AUTO_NEXT_KEY] = if (enabled) "true" else "false"
        }
    }
}
