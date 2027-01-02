package shop.fileboxbd.autobackup

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Login, first backup, every page, WhatsApp restore, cleaning. */
@RunWith(AndroidJUnit4::class)
class FirstPhone {
    private val h = Hands("a")

    @Test fun walk() {
        h.part("login") {
            h.login()
            h.see("কী কী উঠবে?", 30); h.shot("setup")
            h.tap("ব্যাকআপ শুরু করুন")
            h.see("স্টোরেজ", 30)
            Thread.sleep(4000); h.shot("home-running")
            h.swipe(true); h.shot("home-2"); h.swipe(true); h.shot("home-3"); h.swipe(false); h.swipe(false)
        }
        check(h.wrong.size < 4) { "could not get in: " + h.wrong }
        h.part("transfers") { h.tab("আরও"); h.tab("হোম"); h.find("উঠছে")?.click(); Thread.sleep(1200); h.shot("transfers") }
        h.part("finish") {
            h.tab("হোম")
            val end = System.currentTimeMillis() + 240_000
            while (System.currentTimeMillis() < end && h.find("কিছু বাকি নেই") == null && h.find("সব নিরাপদ") == null && h.find("সব উঠে গেছে") == null) Thread.sleep(3000)
            h.shot("home-done")
        }
        h.part("gallery") {
            h.tab("গ্যালারি"); h.see("দিন"); Thread.sleep(3000); h.shot("gallery")
            h.tap("মাস"); h.shot("gallery-month"); h.tap("বছর"); h.shot("gallery-year"); h.tap("দিন")
            h.tap("IMG_turned.jpg"); Thread.sleep(2500); h.shot("viewer")
            h.tap("স্টার"); h.tap("নামান"); Thread.sleep(2500); h.shot("viewer-download"); h.back()
            h.tap("ভিডিও"); Thread.sleep(1500); h.shot("gallery-video")
            h.tap("VID_0001.mp4"); Thread.sleep(3500); h.shot("player"); h.back()
        }
        h.part("files") {
            h.tab("ফাইল"); h.see("সদ্য ওঠা"); h.shot("files")
            h.tap("ডকুমেন্ট"); Thread.sleep(1200); h.shot("files-docs")
            h.tap("dolil.pdf"); Thread.sleep(3000); h.shot("doc-pdf"); h.back()
            h.tap("আবেদন.docx"); Thread.sleep(2000); h.shot("doc-docx"); h.back()
            h.tab("ফাইল"); h.tap("নতুন ফোল্ডার"); h.type("ঈদ ২০২৬"); h.hideKeys(); h.shot("newfolder"); h.tap("ফোল্ডার বানান")
            h.tap("ঈদ ২০২৬"); h.shot("folder-empty"); h.back()
            h.tab("গ্যালারি"); Thread.sleep(1500)
            h.tap("IMG_2400.jpg", long = true); h.tap("IMG_2401.jpg"); h.tap("IMG_2402.jpg"); h.shot("choosing")
            h.tap("ফোল্ডারে"); h.shot("move"); h.tap("ঈদ ২০২৬"); Thread.sleep(800)
            h.tab("ফাইল"); h.tap("ঈদ ২০২৬"); Thread.sleep(1500); h.see("৩টা ফাইল"); h.shot("folder"); h.back()
            h.tap("স্টার"); Thread.sleep(1000); h.shot("starred")
        }
        h.part("upload by hand") {
            h.tab("ফাইল"); h.tap("ফাইল তুলুন"); Thread.sleep(3500); h.shot("system-picker")
            h.d.findObjects(By.textContains("IMG_24")).firstOrNull()?.click() ?: h.miss("a picture in the picker"); Thread.sleep(1500)
            (h.d.findObject(By.textContains("SELECT")) ?: h.d.findObject(By.textContains("Select")) ?: h.d.findObject(By.text("Open")))?.click()
            h.see("ফাইল উঠেছে", 30); h.shot("uploaded")
        }
        h.part("bin") {
            h.tab("গ্যালারি"); Thread.sleep(1200); h.tap("IMG_2403.jpg", long = true); h.tap("মুছুন"); h.shot("delete-ask")
            h.d.findObjects(By.text("মুছুন")).minByOrNull { it.visibleBounds.centerY() }?.click(); Thread.sleep(1500)
            h.tab("আরও"); h.shot("more"); h.swipe(true); h.shot("more-2"); h.tap("রিসাইকেল বিন"); h.see("IMG_2403.jpg"); h.shot("bin"); h.tap("ফেরত"); Thread.sleep(1000); h.see("বিনে কিছু নেই"); h.back()
        }
        h.part("center") {
            h.tab("আরও"); h.tap("ব্যাকআপ সেন্টার"); Thread.sleep(1500); h.shot("center")
            h.tap("নতুন ব্যাকআপ যোগ করুন"); h.tap("ফোনের যে ফোল্ডার থেকে"); Thread.sleep(1000); h.shot("folder-pick"); h.tap("Study"); h.tap("এটাই নিন"); h.shot("newbackup")
            h.tap("নিজের সময়"); h.shot("schedule"); h.tap("ঠিক আছে"); h.tap("সেভ করুন"); Thread.sleep(1500); h.see("Study ফোল্ডার"); h.swipe(true); h.shot("center-2"); h.back()
        }
        h.part("phone") {
            h.tab("আরও"); h.tap("জায়গা খালি"); Thread.sleep(4000); h.shot("storage")
            h.tap("খালি করুন"); h.shot("storage-ask"); h.tap("মুছুন"); Thread.sleep(6000); h.shot("storage-after"); h.back()
            if ("VID_old" in h.sh("ls /sdcard/DCIM/Camera")) h.miss("old video is still on the phone")
            h.tab("গ্যালারি"); h.tap("ভিডিও"); Thread.sleep(1500); h.tap("VID_old.mp4"); Thread.sleep(6000); h.shot("player-telegram"); h.back()
            h.tab("আরও"); h.tap("ফোন পরিষ্কার"); Thread.sleep(3000); h.shot("optimize"); h.tap("দেখে বাছুন"); h.shot("optimize-pick"); h.back(); h.back()
            h.tab("আরও"); h.tap("অ্যাপ ব্যাকআপ"); Thread.sleep(2500); h.shot("apps"); h.back()
        }
        h.part("more") {
            h.tab("আরও"); h.tap("অ্যাকাউন্ট ও ডিভাইস"); Thread.sleep(1200); h.shot("devices"); h.tap("২৪ মাস"); Thread.sleep(1000); h.shot("devices-24"); h.back()
            h.tap("Telegram গ্রুপের ফাইল"); Thread.sleep(1500); h.shot("linked"); h.back()
            h.tap("ব্যাকআপ মিলিয়ে দেখুন"); h.tap("এখনই ২০টা"); Thread.sleep(9000); h.shot("proof"); h.back()
        }
        h.part("vault") {
            h.tab("আরও"); h.tap("জরুরি কাগজ"); h.shot("vault-start"); h.tap("PIN বানিয়ে শুরু করুন"); h.shot("vault-pin")
            h.pin("246810"); h.pin("246810"); h.see("রিকভারি কি"); h.shot("vault-key")
            val key = h.d.findObjects(By.textContains("")).mapNotNull { it.text }.filter { it.matches(Regex("[A-Z0-9]{5}")) }
            h.log("key groups ${key.size}")
            h.tap("আমি খাতায় লিখে রেখেছি"); h.tap("এরপর"); h.type(key.getOrElse(2) { "" }, 0); h.type(key.getOrElse(8) { "" }, 1); h.hideKeys(); h.shot("vault-confirm"); h.tap("মিলিয়ে দেখুন"); Thread.sleep(1200); h.shot("vault-list")
            h.back(); h.tap("জরুরি কাগজ"); h.shot("vault-locked"); h.pin("111111"); h.see("PIN মেলেনি"); h.pin("246810"); h.see("শুধু আপনি খুলতে পারেন")
            h.tap("কাগজ যোগ করুন"); Thread.sleep(3500); h.d.findObjects(By.textContains("IMG_24")).firstOrNull()?.click() ?: h.miss("a picture for the vault"); Thread.sleep(2000)
            h.type("আমার NID"); h.hideKeys(); h.shot("vault-add"); h.tap("রাখুন"); Thread.sleep(4000); h.tap("NID ও জন্ম নিবন্ধন"); h.shot("vault-category"); h.tap("আমার NID"); Thread.sleep(2500); h.shot("vault-paper"); h.back(); h.back(); h.back()
        }
        h.part("whatsapp") {
            h.tab("WhatsApp"); Thread.sleep(2500); h.shot("whatsapp")
            h.tap("এখনই চ্যাটের কপি নিন"); h.see("নতুন কপি উঠেছে", 60); h.shot("whatsapp-copied"); h.swipe(true); h.shot("whatsapp-2"); h.swipe(false)
            h.tap("চ্যাট ফেরত আনুন"); Thread.sleep(1000); h.shot("restore")
            h.tap("চ্যাট আনা শুরু করুন"); h.see("এখন WhatsApp আনইনস্টল করুন", 150); h.shot("restore-uninstall")
            // First say no: everything must stay as it was.
            h.tap("WhatsApp আনইনস্টল করুন"); Thread.sleep(2500); h.shot("system-uninstall")
            (h.d.findObject(By.text("Cancel")) ?: h.d.findObject(By.text("CANCEL")))?.click() ?: h.miss("system cancel"); Thread.sleep(3000)
            if ("WA0000" !in h.sh("find /sdcard/Android/media/com.whatsapp -name *.jpg")) h.miss("photos not put back after Cancel")
            h.tap("WhatsApp আনইনস্টল করুন"); Thread.sleep(2500); h.d.findObject(By.text("OK"))?.click() ?: h.miss("system ok")
            h.see("আবার ইনস্টল করুন", 40); h.shot("restore-install")
            h.log("after uninstall: " + h.sh("find /sdcard/Android/media/com.whatsapp -type f"))
            h.log("install: " + h.sh("pm install /data/local/tmp/wa.apk")); h.d.pressHome(); Thread.sleep(1000); h.open()
            h.tab("WhatsApp"); h.tap("চ্যাট ফেরত আনা মাঝপথে আছে"); h.see("Restore চাপুন", 20); h.shot("restore-last")
            h.tap("চ্যাট এসেছে"); Thread.sleep(2000); h.shot("after-chats-back"); if (h.find("চ্যাট এসেছে") != null) { h.log("second try"); h.tap("চ্যাট এসেছে") }; h.see("চ্যাট ফিরে এসেছে", 60); h.shot("restore-done"); h.tap("ঠিক আছে")
        }
        h.part("settings") {
            h.tab("আরও"); h.tap("সেটিংস"); h.shot("settings"); h.swipe(true); h.shot("settings-2"); h.swipe(false); h.tap("অন্ধকার"); h.shot("settings-dark"); h.back(); h.shot("more-dark")
            h.tab("হোম"); Thread.sleep(1500); h.shot("home-dark"); h.tab("গ্যালারি"); Thread.sleep(1500); h.shot("gallery-dark"); h.tab("WhatsApp"); Thread.sleep(1500); h.shot("whatsapp-dark"); h.tab("ফাইল"); Thread.sleep(1500); h.shot("files-dark")
        }
        assertEquals("", h.wrong.joinToString("\n"))
    }
}

/** The app is empty and the phone's files are gone; everything must come back from "Telegram". */
@RunWith(AndroidJUnit4::class)
class NewPhone {
    private val h = Hands("b")

    @Test fun walk() {
        h.part("login") {
            h.login()
            h.see("কী কী উঠবে?", 30); h.tap("ব্যাকআপ শুরু করুন"); h.see("স্টোরেজ", 30); Thread.sleep(6000); h.shot("home")
        }
        check(h.wrong.size < 4) { "could not get in: " + h.wrong }
        h.part("restore") {
            h.tab("আরও"); h.tap("সব ফেরত আনুন"); h.see("আপনার ব্যাকআপ পাওয়া গেছে", 60); h.shot("found"); h.swipe(true); h.shot("found-2")
            h.tap("আনা শুরু করুন"); Thread.sleep(9000); h.shot("coming")
            val end = System.currentTimeMillis() + 240_000
            while (System.currentTimeMillis() < end && h.find("ফোনে সবই আছে") == null) Thread.sleep(3000)
            h.see("ফোনে সবই আছে", 3); h.shot("all-here")
        }
        h.part("folders are back") { h.tab("ফাইল"); h.see("ঈদ ২০২৬", 20); h.shot("files"); h.tab("হোম"); Thread.sleep(3000); h.shot("home-end") }
        assertEquals("", h.wrong.joinToString("\n"))
    }
}
