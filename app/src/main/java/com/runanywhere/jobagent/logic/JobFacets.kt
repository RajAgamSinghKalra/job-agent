package com.runanywhere.jobagent.logic

object JobFacets {
    val locationChips = listOf(
        "United States", "India", "United Kingdom", "Canada", "Germany",
        "Netherlands", "France", "Ireland", "Singapore", "Australia", "Brazil", "Japan",
    )

    val payChips = listOf(
        0 to "Any pay",
        80_000 to "80k+",
        120_000 to "120k+",
        150_000 to "150k+",
        180_000 to "180k+",
        200_000 to "200k+",
        250_000 to "250k+",
    )

    val postedChips = listOf(
        0 to "Any time",
        7 to "7 days",
        30 to "30 days",
        90 to "90 days",
    )

    fun locationAliases(label: String): List<String> {
        return when (label.trim().lowercase()) {
            "united states", "usa", "us" -> listOf(
                "united states", "usa", "u.s.", "america", "new york", "san francisco",
                "seattle", "austin", "boston", "chicago", "los angeles", "denver",
                "california", "texas", "washington", "remote - us", "us remote",
            )
            "india" -> listOf(
                "india", "bengaluru", "bangalore", "hyderabad", "pune", "mumbai",
                "delhi", "chennai", "noida", "gurgaon", "gurugram",
            )
            "united kingdom", "uk" -> listOf("united kingdom", "uk", "london", "england", "manchester", "edinburgh")
            "canada" -> listOf("canada", "toronto", "vancouver", "montreal", "ottawa")
            "germany" -> listOf("germany", "berlin", "munich", "hamburg", "frankfurt")
            "netherlands" -> listOf("netherlands", "amsterdam", "rotterdam", "eindhoven")
            "france" -> listOf("france", "paris", "lyon")
            "ireland" -> listOf("ireland", "dublin")
            "singapore" -> listOf("singapore")
            "australia" -> listOf("australia", "sydney", "melbourne")
            "brazil" -> listOf("brazil", "sao paulo", "são paulo", "rio de janeiro")
            "japan" -> listOf("japan", "tokyo", "osaka")
            else -> listOf(label.trim().lowercase()).filter { it.length > 1 }
        }
    }

    fun employment(job: NormalizedJob): EmploymentKind {
        val t = blob(job)
        return when {
            tokenIn(t, "intern") || t.contains("internship") -> EmploymentKind.INTERNSHIP
            containsAny(t, "part-time", "part time", "parttime") -> EmploymentKind.PART_TIME
            containsAny(t, "contract", "contractor", "freelance", "consultant") -> EmploymentKind.CONTRACT
            containsAny(t, "temporary", "fixed-term", "fixed term") -> EmploymentKind.TEMPORARY
            containsAny(t, "full-time", "full time", "fulltime", "fte") -> EmploymentKind.FULL_TIME
            else -> EmploymentKind.UNKNOWN
        }
    }

    fun seniority(job: NormalizedJob): Seniority {
        val t = "${job.title} ${job.department}".lowercase()
        return when {
            tokenIn(t, "intern") || t.contains("internship") -> Seniority.INTERN
            containsAny(t, "director", "vp ", "vice president", "head of", "manager") -> Seniority.MANAGER
            containsAny(t, "staff", "principal", "distinguished", "fellow") -> Seniority.STAFF
            containsAny(t, "senior", "sr.", "sr ") -> Seniority.SENIOR
            containsAny(t, "junior", "jr.", "jr ", "associate", "entry-level", "entry level", "new grad", "graduate") ->
                Seniority.JUNIOR
            containsAny(t, "mid-level", "mid level", "intermediate") -> Seniority.MID
            else -> Seniority.UNKNOWN
        }
    }

    fun families(job: NormalizedJob): Set<JobFamily> {
        val t = blob(job)
        val out = mutableSetOf<JobFamily>()
        if (containsAny(t, "android")) out += JobFamily.ANDROID
        if (containsAny(t, "machine learning", "deep learning", "llm", "artificial intelligence") ||
            Regex("(?<![a-z])ai(?![a-z])").containsMatchIn(t) ||
            Regex("(?<![a-z])ml(?![a-z])").containsMatchIn(t)
        ) {
            out += JobFamily.AI_ML
        }
        if (containsAny(t, "data scientist", "data engineer", "data analyst", "analytics", "etl")) out += JobFamily.DATA
        if (containsAny(t, "product manager", "product owner", "program manager") ||
            (t.contains("product") && t.contains("manager"))
        ) {
            out += JobFamily.PRODUCT
        }
        if (containsAny(t, "designer", "design system", "ux ", "ui/ux", "user experience", "user interface")) {
            out += JobFamily.DESIGN
        }
        if (containsAny(t, "sales", "account executive", "account manager", "sdr", "business development")) {
            out += JobFamily.SALES
        }
        if (containsAny(t, "marketing", "brand", "growth marketer", "seo ", "content marketer")) out += JobFamily.MARKETING
        if (containsAny(t, "support", "customer success", "helpdesk", "help desk")) out += JobFamily.SUPPORT
        if (containsAny(t, "recruiter", "people ops", "office manager", "operations", "chief of staff", "finance")) {
            out += JobFamily.OPERATIONS
        }
        if (containsAny(
                t,
                "engineer", "developer", "software", "backend", "frontend", "full stack", "fullstack",
                "sre", "devops", "infrastructure", "android", "ios ", "mobile",
            )
        ) {
            out += JobFamily.ENGINEERING
        }
        if (out.isEmpty()) out += JobFamily.OTHER
        return out
    }

    fun canonicalPlaces(raw: String): List<String> {
        val t = raw.trim().lowercase()
        if (t.isEmpty() || t == "any" || t == "*") return emptyList()
        val hits = locationChips.filter { chip ->
            val aliases = locationAliases(chip)
            t == chip.lowercase() || aliases.any { alias -> t == alias || t.contains(alias) }
        }
        return hits.ifEmpty { listOf(raw.trim()) }
    }

    fun locationNeedles(selected: List<String>): List<String> {
        return selected.flatMap { chip ->
            canonicalPlaces(chip).flatMap { locationAliases(it) } + listOf(chip.trim().lowercase())
        }.map { it.lowercase() }.filter { it.length > 1 }.distinct()
    }

    fun matchesLocation(job: NormalizedJob, selected: List<String>): Boolean {
        if (selected.isEmpty()) return true
        val needles = locationNeedles(selected)
        val loc = job.location.lowercase()
        val header = "$loc ${job.title} ${job.department}".lowercase()
        if (needles.any { hayHas(header, it) }) return true
        if (otherCountry(loc, selected)) return false
        val genericRemote = loc.isBlank() || loc == "remote" || loc == "anywhere" || loc == "worldwide" ||
            loc.startsWith("remote") && needles.none { hayHas(loc, it) }
        if (job.workMode == WorkMode.REMOTE || genericRemote) {
            val desc = HtmlText.strip(job.description).take(2_500).lowercase()
            return needles.any { hayHas(desc, it) }
        }
        return false
    }

    private fun hayHas(hay: String, needle: String): Boolean {
        if (needle.length <= 3) return tokenIn(hay, needle)
        return hay.contains(needle)
    }

    private fun otherCountry(loc: String, selected: List<String>): Boolean {
        if (loc.isBlank()) return false
        val chosen = selected.flatMap { canonicalPlaces(it) }.map { it.lowercase() }.toSet()
        return locationChips.any { chip ->
            if (chip.lowercase() in chosen) return@any false
            locationAliases(chip).any { alias -> hayHas(loc, alias) }
        }
    }

    fun tokenIn(blob: String, token: String): Boolean {
        val t = token.trim().lowercase()
        if (t.length < 3) return blob.contains(t)
        return Regex("(?<![a-z0-9])${Regex.escape(t)}(?![a-z0-9])").containsMatchIn(blob)
    }

    private fun blob(job: NormalizedJob) =
        "${job.title} ${job.department} ${job.location} ${job.description.take(4000)}".lowercase()

    private fun containsAny(text: String, vararg needles: String) = needles.any { text.contains(it) }
}
