package shop.fileboxbd.autobackup.engine

import java.time.LocalDateTime
import java.time.ZoneId

/**
 * When a backup of one folder may run: "auto" (as soon as something is new), "hourly", "daily",
 * or "days:056@22" (Saturday 0 ... Friday 6, at 22:00).
 */
object Schedules {
    val DAY_NAMES = listOf("শনি", "রবি", "সোম", "মঙ্গল", "বুধ", "বৃহ", "শুক্র")
    val DAY_LONG = listOf("শনিবার", "রবিবার", "সোমবার", "মঙ্গলবার", "বুধবার", "বৃহস্পতিবার", "শুক্রবার")
    private const val HOUR = 3600_000L

    data class Weekly(val days: Set<Int>, val hour: Int) {
        override fun toString() = "days:" + days.sorted().joinToString("") + "@" + hour
    }

    fun weekly(s: String): Weekly? {
        if (!s.startsWith("days:")) return null
        val days = s.substringAfter(':').substringBefore('@').mapNotNull { it.digitToIntOrNull() }.filter { it in 0..6 }.toSet()
        val hour = s.substringAfter('@', "").toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        return if (days.isEmpty()) null else Weekly(days, hour)
    }

    /** Saturday first, as people here count the week. */
    private fun LocalDateTime.weekday() = (dayOfWeek.value + 1) % 7

    private fun at(ms: Long, zone: ZoneId) = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()

    fun next(w: Weekly, now: Long, count: Int = 1, zone: ZoneId = ZoneId.systemDefault()): List<Long> {
        val out = ArrayList<Long>()
        var d = at(now, zone).toLocalDate()
        while (out.size < count) {
            val t = d.atTime(w.hour, 0)
            val ms = t.atZone(zone).toInstant().toEpochMilli()
            if (t.weekday() in w.days && ms > now) out += ms
            d = d.plusDays(1)
        }
        return out
    }

    fun previous(w: Weekly, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        var d = at(now, zone).toLocalDate()
        while (true) {
            val t = d.atTime(w.hour, 0)
            val ms = t.atZone(zone).toInstant().toEpochMilli()
            if (t.weekday() in w.days && ms <= now) return ms
            d = d.minusDays(1)
        }
    }

    /** May this folder's files go up now? */
    fun due(schedule: String, lastRun: Long, catchUp: Boolean, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean = when {
        schedule == "hourly" -> now - lastRun >= HOUR
        schedule == "daily" -> now - lastRun >= 24 * HOUR
        else -> {
            val w = weekly(schedule)
            if (w == null) true else {
                val p = previous(w, now, zone)
                // Without "catch up" a missed time is let go after two hours.
                lastRun < p && (catchUp || now - p < 2 * HOUR)
            }
        }
    }

    /** The next moment a job has to be started for this folder, or null when it follows new files. */
    fun nextStart(schedule: String, lastRun: Long, now: Long): Long? = when (schedule) {
        "auto" -> null
        "hourly" -> maxOf(now + 60_000, lastRun + HOUR)
        "daily" -> maxOf(now + 60_000, lastRun + 24 * HOUR)
        else -> weekly(schedule)?.let { next(it, now).first() }
    }
}
