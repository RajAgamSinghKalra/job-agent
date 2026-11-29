package com.runanywhere.jobagent.logic

object ClaimChecker {
    private val tokenSplit = Regex("[^a-z0-9+#./]+")

    fun lexicon(evidence: List<EvidenceItem>, extraSkills: List<String> = emptyList()): Set<String> {
        val words = LinkedHashSet<String>()
        extraSkills.forEach { addTokens(words, it) }
        for (item in evidence) {
            addTokens(words, item.title)
            addTokens(words, item.text)
            item.tags.forEach { addTokens(words, it) }
        }
        return words
    }

    fun flaggedClaims(resumeText: String, lexicon: Set<String>, forbiddenIfMissing: List<String> = emptyList()): List<String> {
        val flags = mutableListOf<String>()
        val lower = resumeText.lowercase()
        for (skill in forbiddenIfMissing) {
            val key = skill.lowercase().trim()
            if (key.isBlank()) continue
            val inResume = containsSkill(lower, key)
            val inLexicon = lexicon.any { containsSkill(it, key) || containsSkill(key, it) }
            if (inResume && !inLexicon) {
                flags += "Introduced unsupported skill: $skill"
            }
        }
        val inventedDegree = Regex("(?i)\\b(ph\\.?d|doctorate|mba|master'?s|bachelor'?s|b\\.tech|m\\.tech)\\b")
        if (inventedDegree.containsMatchIn(resumeText)) {
            val allowed = lexicon.any { it.contains("bachelor") || it.contains("master") || it.contains("phd") || it.contains("mba") || it.contains("b.tech") }
            if (!allowed) flags += "Degree mentioned without profile evidence"
        }
        return flags
    }

    fun stripUnsupportedSkills(resumeText: String, flags: List<String>): String {
        var out = resumeText
        for (flag in flags) {
            val skill = flag.substringAfter("unsupported skill:", "").trim()
            if (skill.isNotBlank()) {
                out = out.replace(Regex("(?i)\\b${Regex.escape(skill)}\\b"), "")
            }
        }
        return out.replace(Regex("\\n{3,}"), "\n\n").trim()
    }

    private fun addTokens(into: MutableSet<String>, text: String) {
        tokenSplit.split(text.lowercase()).filter { it.length >= 2 }.forEach { into += it }
        text.lowercase().split(",", "/", "|", "\n").map { it.trim() }.filter { it.length in 2..40 }.forEach { into += it }
    }

    private fun containsSkill(text: String, skill: String): Boolean {
        val escaped = Regex.escape(skill.trim())
        return Regex("(?<![a-z0-9])$escaped(?![a-z0-9])", RegexOption.IGNORE_CASE).containsMatchIn(text)
    }
}
