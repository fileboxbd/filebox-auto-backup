package shop.fileboxbd.autobackup

import android.content.Intent
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File

/** Taps and looks at the phone like a person. A missing thing is noted and the walk goes on. */
class Hands(private val name: String) {
    private val ins = InstrumentationRegistry.getInstrumentation()
    val d: UiDevice = UiDevice.getInstance(ins)
    private val dir = File(ins.targetContext.getExternalFilesDir(null), "shots").apply { mkdirs() }
    private var n = 0
    val wrong = ArrayList<String>()

    fun log(s: String) { Log.i("FileBoxTest", s) }
    fun miss(s: String) { wrong += s; log("MISSING $s"); shot("missing"); if (wrong.size > 30) throw Error("too much is missing, stopping") }

    /** Pressing back once too often leaves the app; come back in. */
    private fun here() { if (d.currentPackageName != "shop.fileboxbd.backup") { open(); Thread.sleep(1500) } }

    fun open() {
        val i = ins.context.packageManager.getLaunchIntentForPackage("shop.fileboxbd.backup")!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
        ins.context.startActivity(i)
        d.wait(Until.hasObject(By.pkg("shop.fileboxbd.backup")), 20_000)
    }

    fun shot(what: String) {
        Thread.sleep(700)
        d.takeScreenshot(File(dir, "%s-%02d-%s.png".format(name, ++n, what)), 0.5f, 80)
    }

    private fun sel(t: String): List<BySelector> = listOf(By.text(t), By.desc(t), By.textStartsWith(t), By.textContains(t), By.descContains(t))
    fun find(t: String): UiObject2? { fresh(); d.findObject(By.text("Wait"))?.click(); return look(t) }
    /** Compose pages change without telling the test tool, so its old picture of the page is thrown away first. */
    private fun fresh() { if (android.os.Build.VERSION.SDK_INT >= 34) ins.uiAutomation.clearCache() }
    private fun look(t: String): UiObject2? = sel(t).firstNotNullOfOrNull { d.findObject(it) }

    fun see(t: String, seconds: Int = 15): Boolean {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (System.currentTimeMillis() < end) { if (find(t) != null) return true; Thread.sleep(400) }
        miss("see \"$t\"")
        return false
    }

    fun swipe(up: Boolean) { val w = d.displayWidth; val h = d.displayHeight; if (up) d.swipe(w / 2, h * 64 / 100, w / 2, h * 36 / 100, 25) else d.swipe(w / 2, h * 36 / 100, w / 2, h * 64 / 100, 25); Thread.sleep(500) }

    fun tap(t: String, seconds: Int = 6, long: Boolean = false): Boolean = try { tapOnce(t, seconds, long) } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(800); tapOnce(t, seconds, long) }

    private fun tapOnce(t: String, seconds: Int, long: Boolean): Boolean {
        val end = System.currentTimeMillis() + seconds * 1000L
        var o = find(t)
        while (o == null && System.currentTimeMillis() < end) { Thread.sleep(300); o = find(t) }
        var k = 0
        while (o == null && k < 7) { swipe(up = k < 5); o = find(t); k++ }
        // Something half hidden by the menu is brought further up first.
        if (o != null && o.visibleBounds.centerY() > d.displayHeight * 0.9 && !isMenu(t)) { swipe(true); o = find(t) ?: o }
        if (o == null) { miss("tap \"$t\""); return false }
        return try { if (long) o.longClick() else o.click(); Thread.sleep(600); true } catch (e: Exception) { miss("tap \"$t\" ${e.javaClass.simpleName}"); false }
    }

    private fun isMenu(t: String) = t in setOf("হোম", "গ্যালারি", "WhatsApp", "ফাইল", "আরও")

    /** The menu at the bottom. */
    fun tab(t: String) {
        here(); fresh()
        val o = d.findObjects(By.text(t)).maxByOrNull { it.visibleBounds.centerY() }
        if (o == null) miss("tab $t") else o.click()
        Thread.sleep(900)
    }

    fun type(text: String, index: Int = 0) {
        val l = d.wait(Until.findObjects(By.clazz("android.widget.EditText")), 8000)
        if (l == null || l.size <= index) { miss("field for $text"); return }
        l[index].text = text
        Thread.sleep(400)
    }

    /** Puts the keyboard away, if there is one. */
    fun hideKeys() { if ("mInputShown=true" in sh("dumpsys input_method")) { d.pressBack(); Thread.sleep(600) } }
    fun back() { d.pressBack(); Thread.sleep(700) }
    fun sh(c: String): String = d.executeShellCommand(c)
    fun pin(p: String) { p.forEach { x -> (d.wait(Until.findObject(By.desc("$x")), 4000))?.click() ?: miss("key $x"); Thread.sleep(150) }; Thread.sleep(1500) }
    fun part(s: String, f: () -> Unit) { log("== $s"); try { f() } catch (e: Throwable) { if (wrong.size > 30) throw e; miss("$s: $e"); Log.e("FileBoxTest", s, e) } }

    fun login() {
        open()
        see("Telegram নম্বর", 60)
        shot("login")
        type("1700000000")
        tap("কোড পাঠান")
        see("কোডটা লিখুন", 20)
        shot("code")
        type("12345")
        tap("ঢুকুন")
    }
}
