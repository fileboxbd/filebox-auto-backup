package shop.fileboxbd.autobackup.core.media

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import shop.fileboxbd.autobackup.telegram.needsLogin
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FoldersAndDocsTest {
    @Test fun everythingFromTheGalleryIsOneFolder() {
        for (p in listOf("DCIM/Camera/IMG_1.jpg", "Pictures/Screenshots/a.png", "Movies/b.mp4", "Recordings/c.m4a", "Download/d.webp", "MyApp/e.jpg")) {
            assertEquals(p, Source.GALLERY, sourceOfPath(p))
        }
    }

    @Test fun documentsAndWhatsAppStaySeparate() {
        assertEquals(Source.DOCUMENT, sourceOfPath("Documents/dolil.pdf"))
        assertEquals(Source.DOCUMENT, sourceOfPath("Download/bill.docx"))
        assertEquals(Source.WHATSAPP, sourceOfPath("com.whatsapp/Media/WhatsApp Images/IMG-1.jpg"))
        assertEquals(Source.WHATSAPP, sourceOfPath("com.whatsapp/Media/WhatsApp Documents/a.pdf"))
    }

    @Test fun openingIsNotALogout() {
        assertFalse(needsLogin(null))
        assertFalse(needsLogin(TdApi.AuthorizationStateWaitTdlibParameters()))
        assertFalse(needsLogin(TdApi.AuthorizationStateClosed()))
        assertFalse(needsLogin(TdApi.AuthorizationStateReady()))
        assertTrue(needsLogin(TdApi.AuthorizationStateWaitPhoneNumber()))
        assertTrue(needsLogin(TdApi.AuthorizationStateLoggingOut()))
    }

    @Test fun readsWordsOfADocx() {
        val f = File.createTempFile("doc", ".docx")
        ZipOutputStream(f.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("word/document.xml"))
            z.write("<w:document><w:p><w:r><w:t>জমির দলিল</w:t></w:r></w:p><w:p><w:t>A &amp; B</w:t></w:p></w:document>".toByteArray())
            z.closeEntry()
        }
        assertEquals("জমির দলিল\nA & B", DocText.read(f))
        f.delete()
        assertNull(DocText.read(File("x.doc")))
    }
}
