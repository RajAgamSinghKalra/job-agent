package com.runanywhere.jobagent.logic

import com.runanywhere.jobagent.data.StoredProfile

data class MissingField(
    val id: String,
    val label: String,
    val hint: String,
)

object ProfileCompleteness {
    fun missing(p: StoredProfile): List<MissingField> {
        val out = mutableListOf<MissingField>()
        if (p.resumeText.trim().length < 80) {
            out += MissingField("resume", "Resume", "Upload or paste your resume first.")
        }
        if (p.fullName.isBlank()) {
            out += MissingField("fullName", "Full name", "We could not read a name from the resume.")
        }
        if (p.email.isBlank() && p.phone.isBlank()) {
            out += MissingField("contact", "Email or phone", "Need at least one way for employers to reach you.")
        }
        if (p.location.isBlank()) {
            out += MissingField("location", "Location", "City / country you are based in.")
        }
        if (p.skills.isBlank()) {
            out += MissingField("skills", "Skills", "Comma-separated skills from your work.")
        }
        return out
    }

    fun canDiscover(p: StoredProfile): Boolean = p.onboardingComplete && missing(p).isEmpty()
}

object ResumeParser {
    private val emailRe = Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE)
    private val phoneRe = Regex("(?:\\+\\d{1,3}[\\s.-]?)?(?:\\(?\\d{2,4}\\)?[\\s.-]?)?\\d{3,4}[\\s.-]\\d{3,4}")
    private val githubRe = Regex("github\\.com/([A-Za-z0-9-]+)", RegexOption.IGNORE_CASE)
    private val urlRe = Regex("https?://[^\\s)]+", RegexOption.IGNORE_CASE)

    fun parse(raw: String): StoredProfile {
        val text = raw.replace("\r\n", "\n").trim()
        val email = emailRe.find(text)?.value.orEmpty()
        val phone = phoneRe.findAll(text).map { it.value }.firstOrNull { it.any { ch -> ch.isDigit() } && it.count { it.isDigit() } >= 10 }.orEmpty()
        val github = githubRe.find(text)?.groupValues?.getOrNull(1).orEmpty()
        val urls = urlRe.findAll(text).map { it.value }.toList()
        val portfolio = urls.firstOrNull { u ->
            val l = u.lowercase()
            !l.contains("github.com") && !l.contains("linkedin.com") && !l.contains("mailto:")
        }.orEmpty()
        val skills = section(text, listOf("skills", "technical skills", "core competencies", "technologies"))
            .replace("\n", ", ")
            .replace(Regex("[,;•|]+"), ",")
            .split(",")
            .map { it.trim() }
            .filter { it.length in 2..40 }
            .distinct()
            .take(24)
            .joinToString(", ")
        val experience = section(text, listOf("experience", "work experience", "employment", "professional experience")).take(6000)
        val education = section(text, listOf("education", "academics", "academic")).take(2500)
        val summary = section(text, listOf("summary", "profile", "objective", "about")).take(800)
        val roles = Regex("(?im)^(senior |staff |principal |lead )?(software |android |ios |backend |frontend |full[- ]stack |data |ml |machine learning |product )?([a-z]+ )?(engineer|developer|designer|manager|scientist)s?\\b")
            .findAll(text.take(4000))
            .map { it.value.trim() }
            .distinct()
            .take(6)
            .joinToString(", ")
        return StoredProfile(
            fullName = guessName(text, email),
            email = email,
            phone = phone,
            location = guessLocation(text),
            skills = skills,
            experience = experience,
            education = education,
            githubUsername = github,
            portfolioUrl = portfolio,
            objective = summary,
            preferredRoles = roles,
            resumeText = text.take(40_000),
        )
    }

    fun mergeBlanks(base: StoredProfile, extracted: StoredProfile): StoredProfile = base.copy(
        fullName = base.fullName.ifBlank { extracted.fullName },
        email = base.email.ifBlank { extracted.email },
        phone = base.phone.ifBlank { extracted.phone },
        location = base.location.ifBlank { extracted.location },
        workAuth = base.workAuth.ifBlank { extracted.workAuth },
        skills = base.skills.ifBlank { extracted.skills },
        experience = base.experience.ifBlank { extracted.experience },
        education = base.education.ifBlank { extracted.education },
        githubUsername = base.githubUsername.ifBlank { extracted.githubUsername },
        portfolioUrl = base.portfolioUrl.ifBlank { extracted.portfolioUrl },
        objective = if (base.objective.isBlank() || base.objective.startsWith("Find strong")) extracted.objective else base.objective,
        preferredRoles = if (base.preferredRoles.isBlank() || base.preferredRoles.startsWith("AI engineer")) extracted.preferredRoles else base.preferredRoles,
        resumeText = extracted.resumeText.ifBlank { base.resumeText },
    )

    private fun guessName(text: String, email: String): String {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.take(8).toList()
        for (line in lines) {
            if (line.contains("@") || line.startsWith("http", true)) continue
            if (line.length > 60) continue
            val words = line.split(Regex("\\s+")).filter { it.any { ch -> ch.isLetter() } }
            if (words.size in 2..5 && words.all { it.first().isUpperCase() || it.contains("-") }) return line
        }
        val local = email.substringBefore("@").replace(".", " ").replace("_", " ")
        return local.split(" ").filter { it.isNotBlank() }.joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
    }

    private fun guessLocation(text: String): String {
        Regex("(?im)(?:location|based in|lives? in)\\s*[:\\-]?\\s*([A-Za-z .,]{3,60})").find(text)?.groupValues?.getOrNull(1)?.trim()?.let {
            if (it.length > 2) return it.trim(' ', ',', '-')
        }
        Regex("\\b([A-Z][A-Za-z.]+(?:,\\s*[A-Z][A-Za-z.]+){1,3})\\b").findAll(text.take(1500))
            .map { it.groupValues[1] }
            .firstOrNull { it.contains(",") && !it.contains("Inc") && !it.contains("Ltd") }
            ?.let { return it }
        return ""
    }

    private fun section(text: String, headings: List<String>): String {
        val lines = text.lines()
        val start = lines.indexOfFirst { line ->
            val n = line.trim().lowercase().trimEnd(':')
            headings.any { n == it || n.startsWith("$it ") }
        }
        if (start < 0) return ""
        val rest = lines.drop(start + 1)
        val stop = rest.indexOfFirst { line ->
            val n = line.trim()
            n.length in 3..32 && n == n.uppercase() && n.any { it.isLetter() } && !n.contains(",")
        }
        val body = if (stop < 0) rest else rest.take(stop)
        return body.joinToString("\n").trim()
    }
}
