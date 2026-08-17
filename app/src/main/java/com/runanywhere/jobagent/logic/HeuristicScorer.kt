package com.runanywhere.jobagent.logic

object HeuristicScorer {
    fun score(job: NormalizedJob, skills: List<String>, resumeText: String, preferenceBrief: String): JobScores {
        val fail = null
        val jd = "${job.title} ${job.description}".lowercase()
        val skillSet = skills.map { it.trim() }.filter { it.isNotBlank() }
        val matched = skillSet.filter { jd.contains(it.lowercase()) }
        val missing = skillSet.let { _ ->
            extractJdSkills(jd).filter { required ->
                skillSet.none { it.equals(required, ignoreCase = true) || jdSkillCovered(it, required) }
            }
        }.distinct().take(8)
        val resume = resumeText.lowercase()
        val resumeMatched = skillSet.count { resume.contains(it.lowercase()) }
        val fit = if (skillSet.isEmpty()) 40 else ((matched.size.toDouble() / skillSet.size.coerceAtLeast(1)) * 70 + 20).toInt().coerceIn(0, 99)
        val resumeScore = if (skillSet.isEmpty()) 35 else ((resumeMatched.toDouble() / skillSet.size.coerceAtLeast(1)) * 70 + 15).toInt().coerceIn(0, 99)
        val pref = preferenceBrief.lowercase()
        var interest = 55
        if (pref.contains("reject") && pref.split(".").any { line -> line.contains("reject") && jd.contains(line.substringAfter("reject").take(20).trim()) }) {
            interest -= 15
        }
        if (job.workMode == WorkMode.ONSITE && pref.contains("onsite") && (pref.contains("dislike") || pref.contains("reject"))) interest -= 20
        if (job.workMode == WorkMode.REMOTE && pref.contains("remote")) interest += 10
        val roleHits = listOf("ai", "ml", "machine learning", "llm", "inference", "android", "backend", "infrastructure")
            .count { jd.contains(it) && (pref.contains(it) || resume.contains(it) || skillSet.any { s -> s.lowercase().contains(it) }) }
        interest = (interest + roleHits * 4).coerceIn(5, 95)
        val projects = Regex("(?i)(github|project|built|repository)[:\\s]+([A-Za-z0-9._/-]{3,40})")
            .findAll(resumeText).map { it.groupValues[2] }.distinct().take(3).toList()
        val why = buildString {
            if (skillSet.isEmpty()) append("Add skills on your profile for a tighter match")
            else append("Matched ${matched.size} of ${skillSet.size} listed skills")
            if (missing.isNotEmpty()) append("; role also wants ${missing.take(3).joinToString()}")
            if (matched.isEmpty() && skillSet.isNotEmpty()) append(" — little overlap with this listing")
            if (job.salaryMin == null) append("; pay not listed")
        }
        return JobScores(
            fit = fit,
            resume = resumeScore,
            interest = interest,
            matchedSkills = matched.take(8),
            missingSkills = missing,
            relevantProjects = projects,
            why = why,
            worthwhile = fit >= 55 && interest >= 40,
            constraintFail = fail,
            scoredBy = "heuristic",
        )
    }

    private fun jdSkillCovered(have: String, required: String): Boolean {
        val h = have.lowercase()
        val r = required.lowercase()
        return h.contains(r) || r.contains(h)
    }

    fun extractJdSkills(jd: String): List<String> {
        val catalog = listOf(
            "python", "kotlin", "java", "typescript", "javascript", "go", "rust", "c++",
            "android", "ios", "react", "node", "docker", "kubernetes", "ci/cd", "aws",
            "gcp", "azure", "pytorch", "tensorflow", "llm", "cuda", "vulkan", "sql",
            "postgres", "redis", "graphql", "rest", "grpc", "cobol", "cobol/cics",
        )
        return catalog.filter { skill ->
            val escaped = Regex.escape(skill)
            Regex("(?<!\\p{L})$escaped(?!\\p{L})", RegexOption.IGNORE_CASE).containsMatchIn(jd)
        }
    }
}
