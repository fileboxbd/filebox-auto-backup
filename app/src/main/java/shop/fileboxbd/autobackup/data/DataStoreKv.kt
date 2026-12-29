package shop.fileboxbd.autobackup.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import shop.fileboxbd.autobackup.core.kv.KeyValueStore

private val Context.store by preferencesDataStore(name = "filebox")

class DataStoreKv(private val context: Context) : KeyValueStore {
    override suspend fun getLong(key: String): Long? = context.store.data.first()[longPreferencesKey(key)]
    override suspend fun putLong(key: String, value: Long) {
        context.store.edit { it[longPreferencesKey(key)] = value }
    }
    override suspend fun getString(key: String): String? = context.store.data.first()[stringPreferencesKey(key)]
    override suspend fun putString(key: String, value: String) {
        context.store.edit { it[stringPreferencesKey(key)] = value }
    }
    override suspend fun remove(key: String) {
        context.store.edit {
            it.remove(longPreferencesKey(key))
            it.remove(stringPreferencesKey(key))
        }
    }
}
