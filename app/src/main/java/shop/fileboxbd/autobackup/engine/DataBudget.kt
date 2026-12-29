package shop.fileboxbd.autobackup.engine

import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.data.db.DataUsage
import shop.fileboxbd.autobackup.data.db.UsageDao
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Daily mobile data limit (section 7): off, 50, 100, 200, 500 MB; 100 by default.
 * Bytes really sent on a metered network are counted; at the limit everything stops.
 */
@Singleton
class DataBudget @Inject constructor(
    private val kv: KeyValueStore,
    private val usage: UsageDao,
) {
    suspend fun limitMb(): Int = kv.getLong(KEY)?.toInt() ?: DEFAULT_MB

    suspend fun setLimitMb(mb: Int) {
        require(mb in CHOICES)
        kv.putLong(KEY, mb.toLong())
    }

    suspend fun usedToday(today: String = today()): Long = usage.get(today)?.meteredBytes ?: 0

    /** Whether [bytes] more may go over mobile data today. */
    suspend fun allows(bytes: Long, today: String = today()): Boolean = Rule.allows(limitMb(), usedToday(today), bytes)

    suspend fun record(bytes: Long, metered: Boolean, today: String = today()) {
        val cur = usage.get(today) ?: DataUsage(today, 0, 0)
        usage.put(
            if (metered) cur.copy(meteredBytes = cur.meteredBytes + bytes)
            else cur.copy(wifiBytes = cur.wifiBytes + bytes),
        )
    }

    object Rule {
        fun allows(limitMb: Int, used: Long, bytes: Long): Boolean {
            if (limitMb <= 0) return false
            return used + bytes <= limitMb * 1024L * 1024L
        }
    }

    companion object {
        const val KEY = "data_limit_mb"
        const val DEFAULT_MB = 100
        val CHOICES = listOf(0, 50, 100, 200, 500)
        fun today(): String = LocalDate.now().toString()
    }
}
