package shop.fileboxbd.autobackup.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.kv.KeyValueStore

/** Looks that the whole app follows. Read once at start, saved when changed. */
object AppPrefs {
    /** 0 light, 1 dark, 2 like the phone. */
    var theme by mutableStateOf(2)
        private set
    var banglaDigits by mutableStateOf(true)
        private set

    fun isDark(system: Boolean) = when (theme) { 0 -> false; 1 -> true; else -> system }

    suspend fun load(kv: KeyValueStore) {
        theme = (kv.getLong("theme") ?: 2L).toInt()
        banglaDigits = kv.getLong("bangla_digits") != 0L
        BanglaFormat.bangla = banglaDigits
    }

    suspend fun changeTheme(kv: KeyValueStore, v: Int) {
        theme = v
        kv.putLong("theme", v.toLong())
    }

    suspend fun changeDigits(kv: KeyValueStore, on: Boolean) {
        banglaDigits = on
        BanglaFormat.bangla = on
        kv.putLong("bangla_digits", if (on) 1 else 0)
    }
}
