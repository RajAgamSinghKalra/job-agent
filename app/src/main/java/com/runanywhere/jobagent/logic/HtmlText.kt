package com.runanywhere.jobagent.logic

object HtmlText {
    fun strip(html: String): String {
        if (html.isBlank()) return ""
        var s = unescape(unescape(html))
        s = s
            .replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
            .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p>"), "\n\n")
            .replace(Regex("(?i)</div>"), "\n")
            .replace(Regex("(?i)</li>"), "\n")
            .replace(Regex("(?i)</h[1-6]>"), "\n")
            .replace(Regex("<[^>]+>"), " ")
        s = unescape(s)
        return s.replace(Regex("[ \\t\\u00a0]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim()
    }

    fun unescape(s: String): String {
        var out = s
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&apos;", "'", ignoreCase = true)
            .replace("&#39;", "'")
            .replace("&mdash;", "—", ignoreCase = true)
            .replace("&ndash;", "–", ignoreCase = true)
            .replace("&rsquo;", "'", ignoreCase = true)
            .replace("&lsquo;", "'", ignoreCase = true)
            .replace("&rdquo;", "\"", ignoreCase = true)
            .replace("&ldquo;", "\"", ignoreCase = true)
        out = Regex("&#x([0-9a-f]+);", RegexOption.IGNORE_CASE).replace(out) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
        }
        out = Regex("&#(\\d+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
        }
        return out
    }

    fun detectWorkMode(text: String, location: String = ""): WorkMode {
        val t = "$text $location".lowercase()
        val remote = t.contains("remote") || t.contains("work from home") || t.contains("wfh") || t.contains("anywhere")
        val hybrid = t.contains("hybrid")
        val onsite = t.contains("on-site") || t.contains("onsite") || t.contains("in office") || t.contains("in-office")
        return when {
            remote && !hybrid && !onsite -> WorkMode.REMOTE
            hybrid -> WorkMode.HYBRID
            onsite && !remote -> WorkMode.ONSITE
            remote && onsite -> WorkMode.HYBRID
            location.isNotBlank() && !location.equals("unknown", true) && !location.equals("remote", true) -> WorkMode.ONSITE
            else -> WorkMode.UNKNOWN
        }
    }

    fun looksBogusSalary(min: Int?, max: Int?, currency: String?): Boolean {
        if (min == null) return false
        val top = max ?: min
        val cur = currency.orEmpty().uppercase()
        return min == top && min < 25_000 && (cur.isBlank() || cur == "USD" || cur == "$")
    }

    fun extractSalary(text: String): Triple<Int?, Int?, String?> {
        val lpa = Regex("(\\d{1,3}(?:\\.\\d+)?)\\s*(?:[-–to]+\\s*(\\d{1,3}(?:\\.\\d+)?))?\\s*(?:lpa|lakhs?)", RegexOption.IGNORE_CASE)
        lpa.find(text)?.let { m ->
            fun lakhs(raw: String?): Int? = raw?.toDoubleOrNull()?.times(100_000)?.toInt()
            val min = lakhs(m.groupValues.getOrNull(1))
            val max = lakhs(m.groupValues.getOrNull(2)) ?: min
            return Triple(min, max, "INR")
        }
        val money = Regex(
            "(?:(USD|INR|EUR|GBP)\\s*)?(\\$|₹|€|£)\\s*(\\d{1,3}(?:,\\d{3})+|\\d{3,})(k)?(?:\\s*[-–to]+\\s*(?:(USD|INR|EUR|GBP)\\s*)?(?:\\$|₹|€|£)?\\s*(\\d{1,3}(?:,\\d{3})+|\\d{3,})(k)?)?",
            RegexOption.IGNORE_CASE,
        )
        val m = money.find(text) ?: run {
            val kOnly = Regex("\\b(\\d{2,3})k(?:\\s*[-–to]+\\s*(\\d{2,3})k)?\\b", RegexOption.IGNORE_CASE).find(text)
                ?: return Triple(null, null, null)
            val min = kOnly.groupValues[1].toIntOrNull()?.times(1000)
            val max = kOnly.groupValues.getOrNull(2)?.toIntOrNull()?.times(1000) ?: min
            return Triple(min, max, "USD")
        }
        fun parse(raw: String?, k: Boolean): Int? {
            if (raw.isNullOrBlank()) return null
            val n = raw.replace(",", "").toIntOrNull() ?: return null
            return if (k) n * 1000 else n
        }
        val full = m.value.lowercase()
        val minK = m.groupValues.getOrNull(4).orEmpty().equals("k", true)
        val maxK = m.groupValues.getOrNull(7).orEmpty().equals("k", true) || minK
        val min = parse(m.groupValues.getOrNull(3), minK)
        val max = parse(m.groupValues.getOrNull(6), maxK) ?: min
        val cur = when {
            full.contains("₹") || full.contains("inr") -> "INR"
            full.contains("€") || full.contains("eur") -> "EUR"
            full.contains("£") || full.contains("gbp") -> "GBP"
            else -> "USD"
        }
        if (min != null && min < 1000) return Triple(null, null, null)
        return Triple(min, max, cur)
    }
}
