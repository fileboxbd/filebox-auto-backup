package shop.fileboxbd.autobackup.core.caption

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionTest {
    private val sha = "ab".repeat(32)

    @Test fun roundTrip() {
        val c = Caption("file", "a1b2", "DCIM/Camera/IMG_\"1\".jpg", 123, 1798452553, sha, 1, 1)
        assertEquals(c, Caption.parse(c.toJson()))
    }

    @Test fun banglaPath() {
        val c = Caption("file", "d", "ছবি/নতুন ফাইল.jpg", 1, 2, sha, 1, 1)
        assertEquals(c, Caption.parse(c.toJson()))
    }

    @Test fun longPathStaysUnderLimit() {
        val c = Caption("wa_media", "d", "Android/media/com.whatsapp/WhatsApp/Media/".repeat(40) + "x.jpg", 5, 6, sha, 2, 3)
        val json = c.toJson()
        assertTrue(json.length <= Caption.MAX)
        val back = Caption.parse(json)!!
        assertTrue(back.path.endsWith("x.jpg"))
        assertEquals(2, back.part)
        assertEquals(3, back.partTotal)
    }

    @Test fun notOurs() = assertNull(Caption.parse("hello"))
}
