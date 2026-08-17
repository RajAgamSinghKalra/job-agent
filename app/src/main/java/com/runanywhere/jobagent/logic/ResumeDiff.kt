package com.runanywhere.jobagent.logic

object ResumeDiff {
    fun summarize(original: String, tailored: String): List<String> {
        val a = original.lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val b = tailored.lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val added = b - a
        val removed = a - b
        val out = mutableListOf<String>()
        added.take(12).forEach { out += "+ $it" }
        removed.take(8).forEach { out += "− $it" }
        if (out.isEmpty()) out += "Wording and order changed without new standalone lines."
        return out
    }
}

object PreferenceMemory {
    fun fold(existing: String, action: SwipeAction, title: String, company: String, workMode: WorkMode, why: String): String {
        val line = when (action) {
            SwipeAction.LEFT -> "Rejected: $title at $company (${workMode.name.lowercase()}). $why"
            SwipeAction.RIGHT -> "Accepted: $title at $company (${workMode.name.lowercase()}). $why"
            SwipeAction.UP -> "Saved for later: $title at $company."
            SwipeAction.HIDE_COMPANY -> "Hide company: $company. Do not recommend similar."
            SwipeAction.NONE -> return existing
        }
        val lines = (existing.lineSequence().map { it.trim() }.filter { it.isNotEmpty() } + line).distinct().toList()
        return lines.takeLast(40).joinToString("\n")
    }
}
