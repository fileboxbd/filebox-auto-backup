package shop.fileboxbd.autobackup

import org.junit.Assert.*
import org.junit.Test
import shop.fileboxbd.autobackup.data.index.CloudFolder
import shop.fileboxbd.autobackup.data.index.MetaFile
import shop.fileboxbd.autobackup.data.Item
import shop.fileboxbd.autobackup.engine.Schedules
import shop.fileboxbd.autobackup.feature.center.whenText
import shop.fileboxbd.autobackup.feature.gallery.groupShots
import shop.fileboxbd.autobackup.feature.more.ttlChoice
import shop.fileboxbd.autobackup.restore.Bin
import shop.fileboxbd.autobackup.restore.JunkFile
import shop.fileboxbd.autobackup.restore.PhoneCleaner
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

class V2Test {
    private val dhaka = ZoneId.of("Asia/Dhaka")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) = LocalDateTime.of(y, m, d, h, min).atZone(dhaka).toInstant().toEpochMilli()

    @Test fun weeklyTimes() {
        // 2 January 2027 is a Saturday; 6 is Friday.
        val friday = Schedules.weekly("days:6@22")!!
        assertEquals(at(2027, 1, 8, 22), Schedules.next(friday, at(2027, 1, 2, 13), zone = dhaka).single())
        assertEquals(at(2027, 1, 1, 22), Schedules.previous(friday, at(2027, 1, 2, 13), dhaka))
        val two = Schedules.next(Schedules.Weekly(setOf(0, 3), 9), at(2027, 1, 2, 9), 3, dhaka)
        assertEquals(listOf(at(2027, 1, 5, 9), at(2027, 1, 9, 9), at(2027, 1, 12, 9)), two)
        assertNull(Schedules.weekly("days:@22"))
        assertNull(Schedules.weekly("auto"))
        assertEquals("days:06@22", Schedules.Weekly(setOf(6, 0), 22).toString())
    }

    @Test fun dueOrNot() {
        val now = at(2027, 1, 2, 13)
        assertTrue(Schedules.due("auto", now, true, now, dhaka))
        assertFalse(Schedules.due("hourly", now - 30 * 60_000, true, now, dhaka))
        assertTrue(Schedules.due("daily", now - 25 * 3600_000L, true, now, dhaka))
        // Friday 22:00 was missed: only caught up when asked.
        assertTrue(Schedules.due("days:6@22", at(2026, 12, 25, 22), true, now, dhaka))
        assertFalse(Schedules.due("days:6@22", at(2026, 12, 25, 22), false, now, dhaka))
        assertFalse(Schedules.due("days:6@22", at(2027, 1, 1, 22, 5), true, now, dhaka))
    }

    @Test fun scheduleInWords() {
        assertEquals("নতুন কিছু এলেই", whenText("auto"))
        assertTrue(whenText("days:6@22").startsWith("প্রতি শুক্রবার"))
        assertTrue(whenText("days:0123456@2").startsWith("প্রতিদিন"))
    }

    @Test fun foldersSurviveTheTrip() {
        val m = MetaFile(5, listOf(CloudFolder("a1", "ঈদ ২০২৬", 3, true, 9)), listOf(MetaFile.Mark("sha", "DCIM/a.jpg", true, "a1", 0), MetaFile.Mark("s2", "b.pdf", false, null, 77)), mapOf("dev" to "Redmi"))
        assertEquals(m, MetaFile.parse(m.toJson()))
    }

    @Test fun binCountsDown() {
        val now = 100L * Bin.DAY
        assertEquals(30, Bin.daysLeft(now, now))
        assertEquals(1, Bin.daysLeft(now - 29 * Bin.DAY, now))
        assertEquals(0, Bin.daysLeft(now - 40 * Bin.DAY, now))
    }

    @Test fun oldestCopyStays() {
        fun f(p: String, t: Long, s: String) = JunkFile(1, File(p), 10, t, s)
        val extra = PhoneCleaner.extraCopies(listOf(f("/b/x.jpg", 2, "A"), f("/a/x.jpg", 1, "A"), f("/c/y.jpg", 1, "B")))
        assertEquals(listOf("/b/x.jpg"), extra.map { it.file.path })
    }

    @Test fun galleryGroups() {
        fun i(t: Long) = Item("k$t", "DCIM/$t.jpg", 1, t, null, null)
        val l = listOf(i(at(2027, 1, 2, 9)), i(at(2027, 1, 1, 9)), i(at(2026, 12, 31, 9)))
        val today = java.time.LocalDate.of(2027, 1, 2)
        assertEquals(listOf("আজ", "গতকাল"), groupShots(l, 0, dhaka, today).take(2).map { it.title })
        assertEquals(listOf(2, 1), groupShots(l, 1, dhaka, today).map { it.items.size })
        assertEquals(2, groupShots(l, 2, dhaka, today).size)
    }

    @Test fun accountAge() {
        assertEquals(6, ttlChoice(180)); assertEquals(18, ttlChoice(548)); assertEquals(24, ttlChoice(730)); assertEquals(12, ttlChoice(365))
    }
}
