package shop.fileboxbd.autobackup.core.caption

/**
 * The small JSON that travels in every message caption (section 6), for example
 * {"v":1,"k":"file","dev":"a1b2","p":"DCIM/Camera/IMG_1.jpg","s":123,"m":1798452553,"h":"<sha256>","part":[1,1]}
 * It must stay under 1024 characters, so a very long path is shortened from the front.
 */
data class Caption(
    val kind: String,
    val deviceId: String,
    val path: String,
    val size: Long,
    val mtime: Long,
    val sha256: String,
    val part: Int,
    val partTotal: Int,
) {
    fun toJson(limit: Int = MAX): String {
        var p = path
        while (true) {
            val s = build(p)
            if (s.length <= limit || p.length <= 1) return s
            p = "…" + p.takeLast(maxOf(1, p.length - (s.length - limit) - 2))
        }
    }

    private fun build(p: String) = buildString {
        append("{\"v\":1,\"k\":").append(q(kind))
        append(",\"dev\":").append(q(deviceId))
        append(",\"p\":").append(q(p))
        append(",\"s\":").append(size)
        append(",\"m\":").append(mtime)
        append(",\"h\":").append(q(sha256))
        append(",\"part\":[").append(part).append(',').append(partTotal).append("]}")
    }

    companion object {
        const val MAX = 1024
        val KINDS = setOf("file", "wa_chat", "wa_media", "vault", "index")

        private fun q(s: String) = buildString {
            append('"')
            for (c in s) when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
            append('"')
        }

        private val STR = Regex("\"(k|dev|p|h)\":\"((?:[^\"\\\\]|\\\\.)*)\"")
        private val NUM = Regex("\"(s|m|v)\":(-?\\d+)")
        private val PART = Regex("\"part\":\\[(\\d+),(\\d+)]")

        /** Reads a caption back. Returns null when the text is not one of ours. */
        fun parse(text: String): Caption? {
            if (!text.startsWith("{\"v\":1")) return null
            val str = STR.findAll(text).associate { it.groupValues[1] to unescape(it.groupValues[2]) }
            val num = NUM.findAll(text).associate { it.groupValues[1] to it.groupValues[2].toLong() }
            val part = PART.find(text) ?: return null
            val kind = str["k"] ?: return null
            if (kind !in KINDS) return null
            return Caption(
                kind = kind,
                deviceId = str["dev"] ?: "",
                path = str["p"] ?: return null,
                size = num["s"] ?: return null,
                mtime = num["m"] ?: 0,
                sha256 = str["h"] ?: return null,
                part = part.groupValues[1].toInt(),
                partTotal = part.groupValues[2].toInt(),
            )
        }

        private fun unescape(s: String) = buildString {
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    when (val n = s[i + 1]) {
                        'n' -> append('\n'); 'r' -> append('\r'); 't' -> append('\t')
                        'u' -> { append(s.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 }
                        else -> append(n)
                    }
                    i += 2
                } else { append(c); i++ }
            }
        }
    }
}
