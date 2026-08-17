package com.runanywhere.jobagent.logic

object PdfTextExtractor {
    fun extract(bytes: ByteArray): String {
        val latin = String(bytes, Charsets.ISO_8859_1)
        val paren = Regex("\\(((?:\\\\.|[^\\\\)]){2,})\\)")
        val chunks = paren.findAll(latin).map { unescapePdf(it.groupValues[1]) }
            .filter { it.any { ch -> ch.isLetter() } }
            .toList()
        if (chunks.size >= 8) return chunks.joinToString(" ").replace(Regex("\\s+"), " ").trim()
        val ascii = Regex("[\\x20-\\x7E]{5,}").findAll(latin).map { it.value }.filter { it.any { ch -> ch.isLetter() } }
        return ascii.joinToString("\n").take(50_000)
    }

    private fun unescapePdf(s: String): String = s
        .replace("\\n", "\n")
        .replace("\\r", "")
        .replace("\\t", " ")
        .replace("\\(", "(")
        .replace("\\)", ")")
        .replace("\\\\", "\\")
}
