package shop.fileboxbd.autobackup.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class EngineTest {
    private val mb = 1024L * 1024

    @Test fun budgetStopsAtLimit() {
        assertTrue(DataBudget.Rule.allows(50, 45 * mb, 5 * mb))
        assertFalse(DataBudget.Rule.allows(50, 45 * mb, 6 * mb))
        assertFalse(DataBudget.Rule.allows(0, 0, 1))
        assertTrue(DataBudget.Rule.allows(DataBudget.UNLIMITED, 50L * 1024 * mb, 4L * 1024 * mb))
    }

    @Test fun videoWaitsForWifi() {
        assertFalse(Priority.allowedOnMobile("camera", "VID_1.mp4", "any"))
        assertTrue(Priority.allowedOnMobile("camera", "IMG_1.jpg", "any"))
        assertFalse(Priority.allowedOnMobile("camera", "IMG_1.jpg", "wifi"))
    }

    @Test fun documentsFirst() {
        val order = listOf("camera" to "a.jpg", "document" to "b.pdf", "camera" to "c.mp4")
            .sortedBy { Priority.rank(it.first, it.second) }
        assertEquals(listOf("b.pdf", "a.jpg", "c.mp4"), order.map { it.second })
    }

    @Test fun nightDelay() {
        val now = LocalDateTime.of(2026, 12, 29, 23, 0)
        assertEquals(3L * 3600 * 1000 + 30 * 60 * 1000, Scheduler.delayUntil(LocalTime.of(2, 30), now))
        val after = LocalDateTime.of(2026, 12, 29, 2, 30)
        assertEquals(24L * 3600 * 1000, Scheduler.delayUntil(LocalTime.of(2, 30), after))
    }

    @Test fun retentionKeeps30DaysAnd12Months() {
        val zone = ZoneOffset.UTC
        val today = LocalDate.of(2026, 12, 29)
        fun at(d: LocalDate) = d.atTime(2, 30).toInstant(zone).toEpochMilli()
        val all = (0L until 400L).map { at(today.minusDays(it)) }
        val keep = Retention.keep(all, at(today), zone)
        // 30 daily copies plus one for each older month in the last 12 months.
        assertTrue(keep.contains(at(today)))
        assertTrue(keep.contains(at(today.minusDays(29))))
        assertFalse(keep.contains(at(today.minusDays(45))))
        assertFalse(keep.contains(at(today.minusDays(399))))
        assertTrue(keep.size in 39..42)
    }

    @Test fun fileStaysWhileAnySnapshotUsesIt() {
        val all = mapOf(1L to setOf("a", "b"), 2L to setOf("b", "c"))
        assertEquals(setOf("a"), Retention.unusedFiles(all, setOf(2L)))
    }
}
