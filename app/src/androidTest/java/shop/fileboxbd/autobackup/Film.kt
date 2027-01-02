package shop.fileboxbd.autobackup

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.concurrent.thread

/** Calm walks through the app, recorded for the demo video. */
@RunWith(AndroidJUnit4::class)
class Film {
    private val h = Hands("f")
    private val ui get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun clip(name: String, f: () -> Unit) {
        val t = thread { ui.executeShellCommand("screenrecord --bit-rate 14000000 --time-limit 170 /sdcard/film/$name.mp4").let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { s -> s.readBytes() } } }
        Thread.sleep(1500)
        try { h.part(name, f) } finally { Thread.sleep(900); h.sh("pkill -2 screenrecord"); t.join(15_000); Thread.sleep(800) }
    }

    private fun rest(ms: Long = 1400) = Thread.sleep(ms)
    private fun glide(up: Boolean, part: Int = 30) { val w = h.d.displayWidth / 2; val m = h.d.displayHeight / 2; val k = h.d.displayHeight * part / 200; if (up) h.d.swipe(w, m + k, w, m - k, 60) else h.d.swipe(w, m - k, w, m + k, 60); rest(900) }
    private fun write(s: String, index: Int = 0) { for (i in 1..s.length) { h.d.findObjects(By.clazz("android.widget.EditText")).getOrNull(index)?.text = s.take(i); Thread.sleep(70) } }

    @Test fun start() {
        h.sh("mkdir -p /sdcard/film")
        h.open(); h.see("Telegram নম্বর", 60); rest()
        clip("01-login") {
            rest(); write("1712345678"); rest(900); h.tap("কোড পাঠান"); h.see("কোডটা লিখুন"); rest(1800); write("12345"); rest(700); h.tap("ঢুকুন")
            h.see("কী কী উঠবে?", 30); rest(3500); h.tap("ব্যাকআপ শুরু করুন"); h.see("স্টোরেজ", 30); rest(14_000)
        }
        clip("02-running") { h.tap("উঠছে"); rest(9000); glide(true); rest(2500); h.back(); rest(2500); glide(true, 50); rest(2000); glide(true, 50); rest(2500); glide(false, 50); glide(false, 60); rest(3000) }
        h.sh("rm /sdcard/.fake-telegram/slow")
        val end = System.currentTimeMillis() + 300_000
        while (System.currentTimeMillis() < end && h.find("সব নিরাপদ") == null) Thread.sleep(3000)
    }

    /** Run once for each pretended day, so that the page has a few days of chat copies. */
    @Test fun chatCopy() { h.open(); h.see("স্টোরেজ", 60); h.tab("WhatsApp"); h.tap("এখনই চ্যাটের কপি নিন"); h.see("নতুন কপি উঠেছে", 120) }

    @Test fun rest() {
        h.open(); h.see("স্টোরেজ", 60); rest(4000)
        clip("03-home") { rest(5000); glide(true, 50); rest(2500); glide(true, 50); rest(2500); glide(false, 60); glide(false, 60); rest(2000) }
        clip("04-gallery") {
            h.tab("গ্যালারি"); rest(3500); glide(true, 50); glide(true, 50); rest(1500); glide(false, 70); glide(false, 70); h.tap("মাস"); rest(2500); h.tap("বছর"); rest(2500); h.tap("দিন"); rest(1500)
            h.tap("IMG_2400.jpg"); rest(2500); repeat(3) { val w = h.d.displayWidth; val y = h.d.displayHeight / 2; h.d.swipe(w * 85 / 100, y, w * 15 / 100, y, 25); rest(1500) }; h.back(); rest()
            h.tap("ভিডিও"); rest(2000); h.tap("VID_0002.mp4"); rest(7000); h.back(); rest()
        }
        clip("05-bin") {
            h.tab("গ্যালারি"); rest(2000); h.tap("IMG_2403.jpg", long = true); rest(); h.tap("IMG_2402.jpg"); rest(1500); h.tap("মুছুন"); rest(1800)
            h.d.findObjects(By.text("মুছুন")).minByOrNull { it.visibleBounds.centerY() }?.click(); rest(2000); h.tab("আরও"); rest(1500); h.tap("রিসাইকেল বিন"); rest(2500); h.tap("ফেরত"); rest(1500); h.tap("ফেরত"); rest(2500)
        }
        clip("06-whatsapp") { h.tab("WhatsApp"); rest(5000); glide(true, 50); rest(2500); glide(true, 50); rest(2500); glide(false, 70); glide(false, 70); rest(1500); h.tap("চ্যাট ফেরত আনুন"); rest(5000); h.back(); rest() }
        clip("07-files") {
            h.tab("ফাইল"); rest(3000); h.tap("নতুন ফোল্ডার"); rest(1200); write("ঈদের ছবি"); h.hideKeys(); rest(800); glideTapColor(); rest(1200); h.tap("ফোল্ডার বানান"); rest(2000)
            write("বিল"); h.hideKeys(); rest(2500); h.tap("বিদ্যুৎ বিল ডিসেম্বর.pdf"); rest(3500); h.back(); rest(); h.tab("ফাইল"); rest(1000); h.tap("ডকুমেন্ট"); rest(1800); h.d.findObjects(By.desc("স্টার দিন")).firstOrNull()?.click(); rest(900); h.d.findObjects(By.desc("স্টার দিন")).firstOrNull()?.click(); rest(900); h.tap("স্টার"); rest(2500)
        }
        h.tab("আরও"); h.tap("জরুরি কাগজ"); h.tap("PIN বানিয়ে শুরু করুন"); h.pin("246810"); h.pin("246810"); h.see("রিকভারি কি")
        val key = h.d.findObjects(By.textContains("")).mapNotNull { it.text }.filter { it.matches(Regex("[A-Z0-9]{5}")) }
        h.tap("আমি খাতায় লিখে রেখেছি"); h.tap("এরপর"); h.type(key.getOrElse(2) { "" }, 0); h.type(key.getOrElse(8) { "" }, 1); h.hideKeys(); h.tap("মিলিয়ে দেখুন"); rest(1500); h.back()
        clip("08-vault") { h.tap("জরুরি কাগজ"); rest(2000); "246810".forEach { x -> h.d.findObject(By.desc("$x"))?.click(); Thread.sleep(420) }; rest(4500); h.tap("পাসপোর্ট ও ভিসা"); rest(2000); h.back(); rest(1000) }
        clip("09-center") { h.open(); h.see("স্টোরেজ", 30); h.tab("আরও"); rest(2000); h.tap("ব্যাকআপ সেন্টার"); rest(3500); h.tap("নতুন ব্যাকআপ যোগ করুন"); rest(1500); h.tap("ফোনের যে ফোল্ডার থেকে"); rest(1500); h.tap("Study"); rest(900); h.tap("এটাই নিন"); rest(1500); h.tap("নিজের সময়"); rest(3000); h.tap("ঠিক আছে"); rest(1500); h.tap("সেভ করুন"); rest(3000) }
        clip("10-clean") { h.tab("আরও"); rest(); h.tap("জায়গা খালি"); rest(4500); glide(true, 30); rest(2000); h.tap("খালি করুন"); rest(2500); h.d.findObjects(By.text("মুছুন")).minByOrNull { it.visibleBounds.centerY() }?.click(); rest(6000); glide(false, 50); rest(2500) }
        clip("11-dark") { h.tab("আরও"); h.tap("সেটিংস"); rest(2500); h.tap("অন্ধকার"); rest(2500); h.tab("হোম"); rest(4000); h.tab("গ্যালারি"); rest(3000); h.tab("হোম"); rest(1500) }
    }

    private fun glideTapColor() { val w = h.d.displayWidth; val t = h.find("রং")?.visibleBounds ?: return; h.d.click(w * 62 / 100, t.bottom + 110) }

    @Test fun newPhone() {
        h.sh("mkdir -p /sdcard/film"); h.login(); h.see("কী কী উঠবে?", 30); h.tap("ব্যাকআপ শুরু করুন"); h.see("স্টোরেজ", 30); rest(5000)
        clip("12-newphone") { rest(1500); h.tab("আরও"); rest(); h.tap("সব ফেরত আনুন"); h.see("আপনার ব্যাকআপ পাওয়া গেছে", 40); rest(3500); h.tap("আনা শুরু করুন"); rest(16_000); h.tab("গ্যালারি"); rest(4000) }
    }
}
