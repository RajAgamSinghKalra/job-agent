package com.runanywhere.jobagent.logic

object ConstraintFilter {
    fun evaluate(job: NormalizedJob, constraints: UserConstraints): String? {
        val company = job.company.lowercase()
        if (constraints.avoidCompanies.any { it.isNotBlank() && company.contains(it.lowercase()) }) {
            return "Company is on your avoid list"
        }
        val blob = "${job.title} ${job.department} ${job.description}".lowercase()
        if (constraints.avoidSectors.any { it.isNotBlank() && JobFacets.tokenIn(blob, it) }) {
            return "Sector/keyword is on your avoid list"
        }
        when (job.workMode) {
            WorkMode.REMOTE -> if (!constraints.remoteOk) return "Remote roles filtered out"
            WorkMode.HYBRID -> if (!constraints.hybridOk) return "Hybrid roles filtered out"
            WorkMode.ONSITE -> if (!constraints.onsiteOk) return "On-site roles filtered out"
            WorkMode.UNKNOWN -> Unit
        }
        val places = constraints.locations.map { it.trim() }.filter { it.isNotBlank() }
            .ifEmpty { listOf(constraints.location).map { it.trim() }.filter { it.isNotBlank() } }
        if (places.isNotEmpty() && !JobFacets.matchesLocation(job, places)) {
            return "Location does not match ${places.joinToString()}"
        }
        if (constraints.preferredRoles.isNotEmpty()) {
            val title = job.title.lowercase()
            val hit = constraints.preferredRoles.any { role ->
                val tokens = role.lowercase().split(Regex("[^a-z0-9+]+"))
                    .filter { it.length > 2 && it !in ROLE_STOP }
                tokens.isNotEmpty() && tokens.all { title.contains(it) }
            }
            if (!hit) return "Title does not match preferred roles"
        }
        val min = constraints.salaryMin
        val maxWant = constraints.salaryMax
        if (job.salaryMax == null && job.salaryMin == null) {
            if (!constraints.includeUnspecifiedPay && (min != null || maxWant != null)) {
                return "Pay not listed"
            }
        } else {
            val listedMax = job.salaryMax ?: job.salaryMin
            val listedMin = job.salaryMin ?: job.salaryMax
            if (min != null && listedMax != null && listedMax < min) {
                return "Listed max salary is below your minimum"
            }
            if (maxWant != null && listedMin != null && listedMin > maxWant) {
                return "Listed min salary is above your maximum"
            }
        }
        val hours = allowedHours(constraints)
        if (hours.size < 5) {
            val kind = JobFacets.employment(job)
            if (kind == EmploymentKind.UNKNOWN) {
                if (!constraints.includeUnspecifiedHours) return "Hours/type not listed"
            } else if (kind !in hours) {
                return "Hours/type filtered out"
            }
        }
        if (constraints.jobFamilies.isNotEmpty()) {
            val found = JobFacets.families(job)
            if (found.none { it in constraints.jobFamilies }) {
                return "Job type does not match your filters"
            }
        }
        if (constraints.seniorityLevels.isNotEmpty()) {
            val level = JobFacets.seniority(job)
            if (level == Seniority.UNKNOWN) {
                if (!constraints.includeUnspecifiedSeniority) return "Seniority not listed"
            } else if (level !in constraints.seniorityLevels) {
                return "Seniority filtered out"
            }
        }
        val days = constraints.postedWithinDays
        if (days > 0) {
            val posted = job.postedAtMillis
            if (posted != null) {
                val cutoff = System.currentTimeMillis() - days * 24L * 60 * 60 * 1000
                if (posted < cutoff) return "Posted more than $days days ago"
            }
        }
        if (constraints.workAuth.isNotBlank()) {
            val jd = job.description.lowercase()
            val citizenshipOnly = jd.contains("us citizen") || jd.contains("u.s. citizen") ||
                jd.contains("must be a citizen")
            val auth = constraints.workAuth.lowercase()
            if (citizenshipOnly && auth.contains("visa")) {
                return "Job requires citizenship; profile lists visa/work-auth constraints"
            }
        }
        return null
    }

    private val ROLE_STOP = setOf("the", "and", "for", "with", "senior", "staff", "lead", "principal")

    fun passing(jobs: List<NormalizedJob>, constraints: UserConstraints): List<NormalizedJob> {
        return jobs.filter { evaluate(it, constraints) == null }
    }

    private fun allowedHours(c: UserConstraints): Set<EmploymentKind> {
        val out = mutableSetOf<EmploymentKind>()
        if (c.fullTimeOk) out += EmploymentKind.FULL_TIME
        if (c.partTimeOk) out += EmploymentKind.PART_TIME
        if (c.contractOk) out += EmploymentKind.CONTRACT
        if (c.internshipOk) out += EmploymentKind.INTERNSHIP
        if (c.temporaryOk) out += EmploymentKind.TEMPORARY
        return out
    }
}
