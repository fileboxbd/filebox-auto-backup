package shop.fileboxbd.autobackup.core.kv

/** Small settings store. The app implements it with DataStore. */
interface KeyValueStore {
    suspend fun getLong(key: String): Long?
    suspend fun putLong(key: String, value: Long)
    suspend fun getString(key: String): String?
    suspend fun putString(key: String, value: String)
    suspend fun remove(key: String)
}
