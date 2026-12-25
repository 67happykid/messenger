package com.example.messenger.data.server

import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext
import com.example.messenger.domain.server.*
import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.serverPreferences by preferencesDataStore("server_preferences")
private val sortKey = booleanPreferencesKey("sort_by_name")

internal class ServerSortPreferences @Inject constructor(@ApplicationContext context: Context) : SortPreferences {
    private val store = context.applicationContext.serverPreferences
    override val byName = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }.map { it[sortKey] ?: false }

    override suspend fun setByName(value: Boolean) {
        store.edit { it[sortKey] = value }
    }
}
