package shop.fileboxbd.autobackup.core.format

import kotlin.math.abs
import kotlin.math.roundToLong

/** Numbers in Bangla digits, units in English: "১২,৪৮০টি", "৪৩ GB". */
object BanglaFormat {
    private const val DIGITS = "০১২৩৪৫৬৭৮৯"

    fun digits(text: String): String = buildString(text.length) {
        for (c in text) append(if (c in '0'..'9') DIGITS[c - '0'] else c)
    }

    /** 12480 -> "১২,৪৮০" (groups of three, as the design shows). */
    fun number(n: Long): String {
        val s = abs(n).toString()
        val grouped = s.reversed().chunked(3).joinToString(",").reversed()
        return digits(if (n < 0) "-$grouped" else grouped)
    }

    fun count(n: Long): String = number(n) + "টি"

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

    fun date(millis: Long): String =
        digits(java.text.SimpleDateFormat("d MMMM", java.util.Locale("bn", "BD")).format(java.util.Date(millis)))
}
