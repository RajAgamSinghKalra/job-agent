package com.runanywhere.jobagent.logic

object JobFacts {
    fun companyFromApplyUrl(url: String): String? {
        val u = url.lowercase()
        val slug = Regex("greenhouse\\.io/([^/?#]+)").find(u)?.groupValues?.get(1)
            ?: Regex("lever\\.co/([^/?#]+)").find(u)?.groupValues?.get(1)
            ?: Regex("ashbyhq\\.com/([^/?#]+)").find(u)?.groupValues?.get(1)
            ?: return null
        if (slug in setOf("jobs", "embed", "boards", "job-boards", "v1")) return null
        return Watchlist.defaultBoards.firstOrNull { it.slug.equals(slug, ignoreCase = true) }?.company
            ?: slugToName(slug)
    }

    fun looksLikePlace(company: String, location: String): Boolean {
        if (company.isBlank()) return true
        if (company.equals(location, ignoreCase = true)) return true
        val c = company.lowercase().trim()
        if (c == "remote" || c == "unknown" || c.startsWith("remote ") || c.startsWith("remote-") || c.startsWith("remote –")) return true
        val markers = listOf(
            "india", "united states", "united kingdom", "germany", "canada",
            "bangalore", "bengaluru", "gurugram", "gurgaon", "hyderabad", "mumbai",
            "delhi", "chennai", "pune", "noida", "san francisco", "new york",
            "seattle", "london", "berlin", "toronto",
        )
        if (c.startsWith("remote") && markers.any { c.contains(it) }) return true
        if (markers.any { c == it || c.startsWith("$it,") || c.endsWith(", $it") }) return true
        return c.contains(",") && markers.any { c.contains(it) }
    }

    fun repair(job: NormalizedJob): NormalizedJob {
        var out = job
        val cleaned = HtmlText.strip(job.description)
        if (cleaned != job.description) out = out.copy(description = cleaned)
        val inferred = companyFromApplyUrl(out.applyUrl)
        if (inferred != null && looksLikePlace(out.company, out.location)) {
            out = out.copy(company = inferred)
        }
        val mode = HtmlText.detectWorkMode("${out.title} ${out.location} ${out.description}", out.location)
        if (out.workMode == WorkMode.UNKNOWN && mode != WorkMode.UNKNOWN) {
            out = out.copy(workMode = mode)
        }
        if (HtmlText.looksBogusSalary(out.salaryMin, out.salaryMax, out.salaryCurrency)) {
            val (min, max, cur) = HtmlText.extractSalary("${out.title} ${out.description}")
            out = out.copy(salaryMin = min, salaryMax = max, salaryCurrency = cur)
        }
        return out
    }

    private fun slugToName(slug: String): String =
        slug.replace('-', ' ').split(' ').filter { it.isNotBlank() }
            .joinToString(" ") { part -> part.replaceFirstChar { ch -> ch.uppercase() } }
}
