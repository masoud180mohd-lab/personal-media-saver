package com.mediasaver.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mediasaver.core.domain.repository.SearchHistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * DataStore Preferences implementation of [SearchHistoryRepository].
 * Keeps recent search queries strictly on-device with zero network transmission.
 */
@Singleton
class SearchHistoryRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : SearchHistoryRepository {

    private object PreferencesKeys {
        val SEARCH_HISTORY_ENTRIES = stringPreferencesKey("search_history_entries")
    }

    override val recentQueries: Flow<List<String>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            decodeEntries(preferences[PreferencesKeys.SEARCH_HISTORY_ENTRIES])
        }

    override suspend fun recordQuery(query: String) {
        val sanitized = sanitizeEntry(query)
        if (sanitized.isBlank()) return
        dataStore.edit { preferences ->
            val current = decodeEntries(preferences[PreferencesKeys.SEARCH_HISTORY_ENTRIES])
            val updated = buildList {
                add(sanitized)
                current.filterNot { it.equals(sanitized, ignoreCase = true) }
                    .forEach(::add)
            }.take(MAX_HISTORY_ENTRIES)
            preferences[PreferencesKeys.SEARCH_HISTORY_ENTRIES] = encodeEntries(updated)
        }
    }

    override suspend fun removeQuery(query: String) {
        val target = sanitizeEntry(query)
        if (target.isBlank()) return
        dataStore.edit { preferences ->
            val current = decodeEntries(preferences[PreferencesKeys.SEARCH_HISTORY_ENTRIES])
            val updated = current.filterNot { it.equals(target, ignoreCase = true) }
            if (updated.isEmpty()) {
                preferences.remove(PreferencesKeys.SEARCH_HISTORY_ENTRIES)
            } else {
                preferences[PreferencesKeys.SEARCH_HISTORY_ENTRIES] = encodeEntries(updated)
            }
        }
    }

    override suspend fun clearHistory() {
        dataStore.edit { preferences ->
            preferences.remove(PreferencesKeys.SEARCH_HISTORY_ENTRIES)
        }
    }

    companion object {
        const val MAX_HISTORY_ENTRIES = 12
        private const val DELIMITER = "\u001F"
        private val WHITESPACE_REGEX = Regex("\\s+")

        internal fun sanitizeEntry(raw: String): String =
            raw.replace(DELIMITER, " ")
                .map { ch -> if (ch.isISOControl()) ' ' else ch }
                .joinToString("")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
                .take(200)
                .trimEnd()

        internal fun decodeEntries(raw: String?): List<String> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split(DELIMITER)
                .mapNotNull { entry -> sanitizeEntry(entry).takeIf { it.isNotEmpty() } }
                .take(MAX_HISTORY_ENTRIES)
        }

        internal fun encodeEntries(entries: List<String>): String =
            entries.take(MAX_HISTORY_ENTRIES).joinToString(DELIMITER)
    }
}
