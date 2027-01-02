package shop.fileboxbd.autobackup.core.format

import kotlin.math.abs
import kotlin.math.roundToLong

/** Numbers in Bangla digits, units in English: "১২,৪৮০টি", "৪৩ GB". */
object BanglaFormat {
    private const val DIGITS = "০১২৩৪৫৬৭৮৯"

    /** Settings: Bangla digits, or 123. */
    @Volatile var bangla = true

    fun digits(text: String): String = if (!bangla) text else buildString(text.length) {
        for (c in text) append(if (c in '0'..'9') DIGITS[c - '0'] else c)
    }

    /** 12480 -> "১২,৪৮০" (groups of three, as the design shows). */
    fun number(n: Long): String {
        val s = abs(n).toString()
        val grouped = s.reversed().chunked(3).joinToString(",").reversed()
        return digits(if (n < 0) "-$grouped" else grouped)
    }

    fun count(n: Long): String = number(n) + "টা"

    /** Bytes -> "৪৩ GB", "২১.৬ GB", "৩৪ MB". One decimal below 100, none above. */
    fun size(bytes: Long): String {
        val units = listOf("B", "KB", "MB", "GB", "TB")
        var v = bytes.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
        val text = when {
            i == 0 || v >= 100 -> v.roundToLong().toString()
            else -> {
                val r = (v * 10).roundToLong()
                if (r % 10 == 0L) (r / 10).toString() else "${r / 10}.${r % 10}"
            }
        }
        return digits(text) + " " + units[i]
    }

    fun percent(p: Int): String = digits(p.toString()) + "%"

    /** 1798452553000 -> "২৮ ডিসেম্বর, ২:১০ AM" style text. */
    fun dateTime(millis: Long): String =
        digits(java.text.SimpleDateFormat("d MMMM, h:mm a", java.util.Locale("bn", "BD")).format(java.util.Date(millis)))

    fun time(millis: Long): String {
        val t = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        return hour(t.hour) + " " + digits("${if (t.hour % 12 == 0) 12 else t.hour % 12}:" + "%02d".format(t.minute))
    }

    /** "রাত", "সকাল" and so on. */
    /** "রাত ১০টা" for 22. */
    fun clock(h: Int): String = hour(h) + " " + digits(((h + 11) % 12 + 1).toString()) + "টা"

    fun hour(h: Int): String = when (h) {
        in 4..5 -> "ভোর"
        in 6..11 -> "সকাল"
        in 12..14 -> "দুপুর"
        in 15..17 -> "বিকাল"
        in 18..19 -> "সন্ধ্যা"
        else -> "রাত"
    }

    /** "এইমাত্র", "৫ মিনিট আগে", "আজ রাত ২:১০", "২৮ ডিসেম্বর". */
    fun ago(millis: Long, now: Long = System.currentTimeMillis()): String {
        val zone = java.time.ZoneId.systemDefault()
        val day = java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val min = (now - millis) / 60_000
        return when {
            min < 1 -> "এইমাত্র"
            min < 60 -> number(min) + " মিনিট আগে"
            day == today -> "আজ " + time(millis)
            day == today.minusDays(1) -> "গতকাল " + time(millis)
            else -> date(millis)
        }
    }

    fun date(millis: Long): String =
        digits(java.text.SimpleDateFormat("d MMMM", java.util.Locale("bn", "BD")).format(java.util.Date(millis)))
}
