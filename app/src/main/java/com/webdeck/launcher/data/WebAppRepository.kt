package com.webdeck.launcher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.webdeck.launcher.local.LocalWebAppImporter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.webDeckDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "webdeck_prefs_v2"
)

class WebAppRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val appsKey = stringPreferencesKey("saved_web_apps_json")
    private val initializedKey = booleanPreferencesKey("starter_apps_initialized_v2")

    val webApps: Flow<List<WebAppItem>> = context.webDeckDataStore.data.map { prefs ->
        val raw = prefs[appsKey]
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<WebAppItem>>(raw) }
                .getOrDefault(emptyList())
        }
    }

    suspend fun ensureSampleAppIfFirstRun() {
        val alreadyInit = context.webDeckDataStore.data.first()[initializedKey] ?: false
        if (alreadyInit) return

        val sample = runCatching { LocalWebAppImporter.installBuiltInSampleApp(context) }.getOrNull()
        context.webDeckDataStore.edit { prefs ->
            if (prefs[initializedKey] != true) {
                val initial = listOfNotNull(sample)
                prefs[appsKey] = json.encodeToString(initial)
                prefs[initializedKey] = true
            }
        }
    }

    suspend fun getById(id: String): WebAppItem? {
        return webApps.first().firstOrNull { it.id == id }
    }

    suspend fun upsert(item: WebAppItem) {
        context.webDeckDataStore.edit { prefs ->
            val current = decodeList(prefs[appsKey]).toMutableList()
            val index = current.indexOfFirst { it.id == item.id }
            if (index >= 0) {
                current[index] = item
            } else {
                current.add(0, item)
            }
            prefs[appsKey] = json.encodeToString(current)
            prefs[initializedKey] = true
        }
    }

    suspend fun delete(id: String) {
        LocalWebAppImporter.deleteAppFiles(context, id)
        context.webDeckDataStore.edit { prefs ->
            val updated = decodeList(prefs[appsKey]).filterNot { it.id == id }
            prefs[appsKey] = json.encodeToString(updated)
        }
    }

    suspend fun markOpened(id: String, timestamp: Long = System.currentTimeMillis()) {
        context.webDeckDataStore.edit { prefs ->
            val current = decodeList(prefs[appsKey]).map { app ->
                if (app.id == id) app.copy(lastOpenedAt = timestamp) else app
            }
            prefs[appsKey] = json.encodeToString(current)
        }
    }

    private fun decodeList(raw: String?): List<WebAppItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<WebAppItem>>(raw) }
            .getOrDefault(emptyList())
    }
}
