package com.runanywhere.jobagent.logic

object JobIds {
    fun of(source: String, sourceId: String, company: String, title: String, applyUrl: String): String {
        val raw = listOf(source.lowercase(), sourceId, company.lowercase().trim(), title.lowercase().trim(), canonicalizeUrl(applyUrl))
            .joinToString("|")
        return Integer.toHexString(raw.hashCode())
    }

    fun canonicalizeUrl(url: String): String {
        return url.trim().lowercase()
            .substringBefore("#")
            .substringBefore("?")
            .trimEnd('/')
    }

    fun companyKey(company: String): String = company.lowercase().replace(Regex("[^a-z0-9]+"), "")
}

object JobDedupe {
    fun key(job: NormalizedJob): String {
        val url = JobIds.canonicalizeUrl(job.applyUrl)
        if (url.isNotBlank()) return "url:$url"
        return "ct:${JobIds.companyKey(job.company)}|${job.title.lowercase().trim()}"
    }

    fun merge(existing: List<NormalizedJob>, incoming: List<NormalizedJob>): List<NormalizedJob> {
        val map = LinkedHashMap<String, NormalizedJob>()
        for (job in existing) map[key(job)] = job
        for (job in incoming) {
            val k = key(job)
            val prev = map[k]
            map[k] = if (prev == null) job else preferRicher(prev, job)
        }
        return map.values.toList()
    }

    private fun preferRicher(a: NormalizedJob, b: NormalizedJob): NormalizedJob {
        val aScore = a.description.length + if (a.salaryMin != null) 50 else 0
        val bScore = b.description.length + if (b.salaryMin != null) 50 else 0
        return if (bScore > aScore) b.copy(id = a.id) else a
    }
}
