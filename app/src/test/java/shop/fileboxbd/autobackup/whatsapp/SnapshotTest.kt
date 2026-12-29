package shop.fileboxbd.autobackup.whatsapp

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SnapshotTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun phone(): Pair<File, File> {
        val storage = tmp.newFolder("storage")
        val root = File(storage, "Android/media/com.whatsapp/WhatsApp")
        File(root, "Databases").mkdirs()
        File(root, "Backups").mkdirs()
        File(root, "Media/WhatsApp Images/Sent").mkdirs()
        File(root, "Media/.Statuses").mkdirs()
        File(root, "Databases/msgstore.db.crypt14").writeText("A")
        File(root, "Databases/msgstore-increment-1.db.crypt14").writeText("B")
        File(root, "Backups/stickers.db.crypt14").writeText("C")
        File(root, "Media/WhatsApp Images/Sent/x.jpg").writeText("D")
        File(root, "Media/.Statuses/s.jpg").writeText("E")
        return storage to root
    }

    @Test fun findsNewPath() {
        val (storage, root) = phone()
        assertEquals(root, WaLayout.findRoot(WaApp.WHATSAPP, storage))
    }

    @Test fun snapshotHasWholeSetIncludingIncrements() = runBlocking {
        val (_, root) = phone()
        val snap = SnapshotMaker(settleMillis = 1).make(WaApp.WHATSAPP, root, tmp.newFolder("work"))
        val names = snap.files.map { it.rel }
        assertTrue("Databases/msgstore-increment-1.db.crypt14" in names)
        assertTrue("Backups/stickers.db.crypt14" in names)
        assertEquals("A", File(snap.dir, "Databases/msgstore.db.crypt14").readText())
    }

    @Test fun mediaSkipsStatuses() {
        val (_, root) = phone()
        assertEquals(listOf("Media/WhatsApp Images/Sent/x.jpg"), WaLayout.mediaFiles(root).map { it.rel })
    }

    @Test fun fingerprintChangesWhenFileChanges() {
        val (_, root) = phone()
        val a = WaLayout.fingerprint(root)
        File(root, "Databases/msgstore-increment-2.db.crypt14").writeText("F")
        assertNotEquals(a, WaLayout.fingerprint(root))
    }
}
