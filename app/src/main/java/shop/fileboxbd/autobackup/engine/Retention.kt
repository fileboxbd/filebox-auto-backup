package shop.fileboxbd.autobackup.engine

import java.time.Instant
import java.time.ZoneId

/**
 * Which WhatsApp snapshots to keep (section 8.4.7): one per day for the last 30 days,
 * and one per month for 12 months. A file is deleted only when no kept snapshot uses it.
 */
object Retention {
    fun keep(takenAt: List<Long>, now: Long, zone: ZoneId = ZoneId.systemDefault(), days: Int = 30, months: Int = 12): Set<Long> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val byDay = takenAt.groupBy { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        val keep = HashSet<Long>()
        for ((day, list) in byDay) {
            if (!day.isBefore(today.minusDays(days.toLong() - 1))) keep += list.max()
        }
        val byMonth = takenAt.groupBy { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().withDayOfMonth(1) }
        val firstMonth = today.withDayOfMonth(1).minusMonths(months.toLong() - 1)
        for ((month, list) in byMonth) {
            if (!month.isBefore(firstMonth)) keep += list.max()
        }
        return keep
    }

    /** Files (by SHA-256) that no kept snapshot refers to any more. */
    fun unusedFiles(all: Map<Long, Set<String>>, kept: Set<Long>): Set<String> {
        val used = kept.flatMap { all[it].orEmpty() }.toSet()
        return all.values.flatten().toSet() - used
    }
}
