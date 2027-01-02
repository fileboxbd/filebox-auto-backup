package shop.fileboxbd.autobackup.whatsapp

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files

class MediaRootsTest {
    private fun put(f: File, text: String) { f.parentFile?.mkdirs(); f.writeText(text) }

    @Test fun nothingWhatsAppKeepsIsLeftOut() {
        val s = Files.createTempDirectory("wa").toFile()
        put(File(s, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/a.jpg"), "1")
        put(File(s, "Android/media/com.whatsapp/WhatsApp/accounts/1001/Media/WhatsApp Video/b.mp4"), "2")
        put(File(s, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/empty.jpg"), "")
        put(File(s, "Android/media/com.whatsapp/WhatsApp/Media/.Statuses/c.jpg"), "3")
        put(File(s, "WhatsApp/Media/WhatsApp Images/old.jpg"), "4")
        val all = WaLayout.mediaRoots(WaApp.WHATSAPP, s).flatMap { WaLayout.mediaFiles(it) }.map { it.rel.substringAfterLast('/') }.sorted()
        assertEquals(listOf("a.jpg", "b.mp4", "old.jpg"), all)
        s.deleteRecursively()
    }
}
