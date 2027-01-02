package shop.fileboxbd.autobackup.core.media

import java.io.File
import java.util.zip.ZipFile

/** The plain words of a document, read on the phone, so the person can see what it is. */
object DocText {
    private const val MAX_XML = 4 * 1024 * 1024
    private const val MAX_CHARS = 60_000

    /** Null when this kind of file cannot be read as text here. */
    fun read(file: File): String? = when (file.extension.lowercase()) {
        "txt", "csv" -> file.inputStream().use { String(readUpTo(it, MAX_CHARS * 3), Charsets.UTF_8) }
        "docx" -> zip(file) { it == "word/document.xml" }
        "pptx" -> zip(file) { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
        "xlsx" -> zip(file) { it == "xl/sharedStrings.xml" }
        "odt" -> zip(file) { it == "content.xml" }
        else -> null
    }?.trim()?.take(MAX_CHARS)?.ifEmpty { null }

    private fun zip(file: File, want: (String) -> Boolean): String = ZipFile(file).use { z ->
        z.entries().asSequence().filter { want(it.name) }
            .sortedWith(compareBy({ it.name.length }, { it.name })) // slide2 before slide10
            .joinToString("\n\n") { e -> z.getInputStream(e).use { plain(String(readUpTo(it, MAX_XML), Charsets.UTF_8)) } }
    }

    private fun readUpTo(input: java.io.InputStream, max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < max) {
            val n = input.read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** Office XML to lines: each paragraph, table row or cell text ends a line. */
    fun plain(xml: String): String = xml
        .replace(Regex("</(w:p|a:p|text:p|text:h|si)>"), "\n")
        .replace(Regex("<(w:tab|w:br|text:tab)[^>]*/>"), " ")
        .replace(Regex("<[^>]*>"), "")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
        .lines().joinToString("\n") { it.trim() }
        .replace(Regex("\n{3,}"), "\n\n")
}
