package com.runanywhere.jobagent.logic

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JobDedupeTest {
    @Test
    fun mergesSameApplyUrl() {
        val a = job("1", "Acme", "Android", "https://jobs.example.com/x?ref=1")
        val b = job("2", "Acme Inc", "Android Engineer", "https://jobs.example.com/x#frag")
        val merged = JobDedupe.merge(listOf(a), listOf(b))
        assertEquals(1, merged.size)
    }

    @Test
    fun keepsDistinctJobs() {
        val a = job("1", "Acme", "Android", "https://a.example/1")
        val b = job("2", "Beta", "iOS", "https://b.example/2")
        assertEquals(2, JobDedupe.merge(listOf(a), listOf(b)).size)
    }
}

class ConstraintFilterTest {
    @Test
    fun avoidsCompany() {
        val job = job("1", "EvilCorp", "Engineer", "https://e/1")
        val fail = ConstraintFilter.evaluate(job, UserConstraints(avoidCompanies = listOf("evilcorp")))
        assertEquals("Company is on your avoid list", fail)
    }

    @Test
    fun salaryFloor() {
        val job = job("1", "Acme", "Eng", "https://a/1").copy(salaryMax = 80_000)
        val fail = ConstraintFilter.evaluate(job, UserConstraints(salaryMin = 120_000))
        assertNotNull(fail)
    }

    @Test
    fun remoteAllowed() {
        val job = job("1", "Acme", "Eng", "https://a/1").copy(workMode = WorkMode.REMOTE)
        assertNull(ConstraintFilter.evaluate(job, UserConstraints(remoteOk = true)))
    }

    @Test
    fun remoteRejected() {
        val job = job("1", "Acme", "Eng", "https://a/1").copy(workMode = WorkMode.REMOTE)
        assertEquals("Remote roles filtered out", ConstraintFilter.evaluate(job, UserConstraints(remoteOk = false)))
    }

    @Test
    fun locationChipMatchesCityAlias() {
        val job = job("1", "Acme", "Android Engineer", "https://a/1").copy(location = "Bengaluru, India")
        assertNull(ConstraintFilter.evaluate(job, UserConstraints(locations = listOf("India"))))
        assertNotNull(ConstraintFilter.evaluate(job, UserConstraints(locations = listOf("United States"), remoteOk = false)))
    }

    @Test
    fun indiaFilterKeepsRemoteIndiaAndDropsGenericRemote() {
        val india = UserConstraints(locations = listOf("India"), remoteOk = true, onsiteOk = true)
        val remoteIndia = job("1", "Coinbase", "PM", "https://a/1").copy(location = "Remote - India", workMode = WorkMode.REMOTE)
        val generic = job("2", "Acme", "Eng", "https://a/2").copy(location = "Remote", workMode = WorkMode.REMOTE)
        val nyc = job("3", "Acme", "Eng", "https://a/3").copy(location = "New York, NY", workMode = WorkMode.ONSITE)
        val gurugram = job("4", "Acme", "Eng", "https://a/4").copy(location = "Gurugram, India", workMode = WorkMode.ONSITE)
        assertNull(ConstraintFilter.evaluate(remoteIndia, india))
        assertNotNull(ConstraintFilter.evaluate(generic, india))
        assertNotNull(ConstraintFilter.evaluate(nyc, india))
        assertNull(ConstraintFilter.evaluate(gurugram, india))
    }

    @Test
    fun profileCityExpandsToIndia() {
        assertTrue(JobFacets.canonicalPlaces("Bengaluru, India").contains("India"))
        val job = job("1", "Acme", "Eng", "https://a/1").copy(location = "Hyderabad, India")
        assertNull(ConstraintFilter.evaluate(job, UserConstraints(locations = JobFacets.canonicalPlaces("Bengaluru, India"))))
    }

    @Test
    fun internFilteredWhenHoursUnchecked() {
        val job = job("1", "Acme", "Software Engineering Intern", "https://a/1")
            .copy(description = "Summer internship")
        val fail = ConstraintFilter.evaluate(
            job,
            UserConstraints(internshipOk = false, includeUnspecifiedHours = false),
        )
        assertEquals("Hours/type filtered out", fail)
    }

    @Test
    fun cryptoDoesNotMatchCryptography() {
        val job = job("1", "Acme", "Cryptography Engineer", "https://a/1")
            .copy(description = "Applied cryptography and TLS")
        assertNull(ConstraintFilter.evaluate(job, UserConstraints(avoidSectors = listOf("crypto", "gambling"))))
    }

    @Test
    fun androidFamilyFilter() {
        val android = job("1", "Acme", "Staff Android Engineer", "https://a/1")
        val sales = job("2", "Acme", "Account Executive", "https://a/2").copy(description = "Enterprise sales")
        val onlyAndroid = UserConstraints(jobFamilies = listOf(JobFamily.ANDROID))
        assertNull(ConstraintFilter.evaluate(android, onlyAndroid))
        assertNotNull(ConstraintFilter.evaluate(sales, onlyAndroid))
    }

    @Test
    fun payFloorStillWorks() {
        val job = job("1", "Acme", "Eng", "https://a/1").copy(salaryMin = 80_000, salaryMax = 90_000)
        assertNotNull(ConstraintFilter.evaluate(job, UserConstraints(salaryMin = 150_000)))
        assertNull(ConstraintFilter.evaluate(job, UserConstraints(salaryMin = 80_000)))
    }
}

class ClaimCheckerTest {
    @Test
    fun rejectsFabricatedCobol() {
        val evidence = listOf(
            EvidenceItem("1", EvidenceSource.PROFILE, "Skills", "Kotlin Android Docker", listOf("kotlin", "android", "docker")),
        )
        val lexicon = ClaimChecker.lexicon(evidence, listOf("Kotlin", "Android", "Docker"))
        val flags = ClaimChecker.flaggedClaims(
            "Senior COBOL engineer with 10 years of CICS.",
            lexicon,
            listOf("cobol"),
        )
        assertTrue(flags.any { it.contains("cobol", ignoreCase = true) })
        val cleaned = ClaimChecker.stripUnsupportedSkills("Used COBOL and Kotlin", flags)
        assertFalse(cleaned.lowercase().contains("cobol"))
        assertTrue(cleaned.contains("Kotlin"))
    }

    @Test
    fun allowsGithubBackedCicd() {
        val evidence = listOf(
            EvidenceItem("gh", EvidenceSource.GITHUB, "Repo", ".github/workflows ci/cd docker", listOf("github-actions", "docker")),
        )
        val lexicon = ClaimChecker.lexicon(evidence)
        val flags = ClaimChecker.flaggedClaims("Improved CI/CD using GitHub Actions.", lexicon, listOf("ci/cd", "docker"))
        assertTrue(flags.isEmpty())
    }

    @Test
    fun doesNotTreatJavaScriptAsEvidenceForJava() {
        val evidence = listOf(
            EvidenceItem("profile", EvidenceSource.PROFILE, "Skills", "JavaScript", listOf("JavaScript")),
        )
        val flags = ClaimChecker.flaggedClaims(
            "Built production services in JavaScript and Java.",
            ClaimChecker.lexicon(evidence),
            listOf("Java"),
        )

        assertTrue(flags.any { it.contains("Java", ignoreCase = true) })
    }

    @Test
    fun doesNotMatchShortSkillInsideAnotherWord() {
        val evidence = listOf(
            EvidenceItem("profile", EvidenceSource.PROFILE, "Skills", "Ongoing projects", listOf("ongoing")),
        )
        val flags = ClaimChecker.flaggedClaims(
            "I have Go and ongoing project experience.",
            ClaimChecker.lexicon(evidence),
            listOf("Go"),
        )

        assertTrue(flags.any { it.contains("Go", ignoreCase = true) })
    }
}

class JobNormalizerTest {
    @Test
    fun greenhouseParsesTitleAndUrl() {
        val json = JSONObject().put(
            "jobs",
            JSONArray().put(
                JSONObject()
                    .put("id", 99)
                    .put("title", "Staff Android Engineer")
                    .put("absolute_url", "https://boards.greenhouse.io/acme/jobs/99")
                    .put("content", "<p>Remote Kotlin role. Salary \$180k-220k</p>")
                    .put("location", JSONObject().put("name", "Remote")),
            ),
        )
        val jobs = JobNormalizer.fromGreenhouse("Acme", json)
        assertEquals(1, jobs.size)
        assertEquals("Staff Android Engineer", jobs[0].title)
        assertEquals("Acme", jobs[0].company)
        assertEquals(WorkMode.REMOTE, jobs[0].workMode)
        assertEquals("greenhouse", jobs[0].source)
        assertEquals(180_000, jobs[0].salaryMin)
    }

    @Test
    fun greenhouseDoesNotUseOfficeCityAsCompany() {
        val json = JSONObject().put(
            "jobs",
            JSONArray().put(
                JSONObject()
                    .put("id", 1)
                    .put("title", "Supervisor, Hosting")
                    .put("absolute_url", "https://boards.greenhouse.io/cloudkitchens/jobs/1")
                    .put("content", "<p>On-site role in Gurugram. Team of 12.</p>")
                    .put("location", JSONObject().put("name", "Gurugram, India"))
                    .put("offices", JSONArray().put(JSONObject().put("name", "Gurugram, India"))),
            ),
        )
        val jobs = JobNormalizer.fromGreenhouse("CloudKitchens", json)
        assertEquals("CloudKitchens", jobs[0].company)
        assertEquals("Gurugram, India", jobs[0].location)
        assertEquals(WorkMode.ONSITE, jobs[0].workMode)
        assertNull(jobs[0].salaryMin)
    }

    @Test
    fun sharedDocumentDoesNotInventCompanyFromSilence() {
        val job = JobNormalizer.fromSharedDocument("https://careers.example.com/job/1", "", "", "<html><body>Backend Engineer about Example</body></html>")
        assertTrue(job.description.contains("Backend Engineer"))
        assertEquals("share", job.source)
    }
}

class WatchlistTest {
    @Test
    fun parsesUserSlugs() {
        val boards = Watchlist.parseUserSlugs("greenhouse:stripe:Stripe\n# comment\nlever:palantir")
        assertEquals(2, boards.size)
        assertEquals("stripe", boards[0].slug)
        assertEquals("palantir", boards[1].slug)
    }
}

class HtmlTextTest {
    @Test
    fun stripsTags() {
        assertEquals("Hello\nworld", HtmlText.strip("<p>Hello<br/>world</p>"))
    }

    @Test
    fun stripsJobPostingHtmlAndNbsp() {
        val raw = """<div class="content-intro"><p>Ready to do the most impactful work of your career? At&nbsp;<a href="https://www.coinbase.com/">Coinbase</a></p></div>"""
        val text = HtmlText.strip(raw)
        assertFalse(text.contains("<div"))
        assertFalse(text.contains("&nbsp;"))
        assertTrue(text.contains("Coinbase"))
        assertTrue(text.contains("impactful work"))
    }

    @Test
    fun salaryIgnoresBareTeamSize() {
        val (min, _, _) = HtmlText.extractSalary("On-site role in Gurugram. Team of 12.")
        assertNull(min)
    }

    @Test
    fun salaryParsesUsdK() {
        val (min, max, cur) = HtmlText.extractSalary("Remote Kotlin role. Salary $180k-220k")
        assertEquals(180_000, min)
        assertEquals(220_000, max)
        assertEquals("USD", cur)
    }
}

class JobFactsTest {
    @Test
    fun companyFromGreenhouseUrl() {
        assertEquals(
            "CloudKitchens",
            JobFacts.companyFromApplyUrl("https://boards.greenhouse.io/cloudkitchens/jobs/1"),
        )
    }

    @Test
    fun placeNameIsNotACompany() {
        assertTrue(JobFacts.looksLikePlace("Gurugram, India", "Gurugram, India"))
        assertFalse(JobFacts.looksLikePlace("Stripe", "Gurugram, India"))
    }
}

class HeuristicScorerTest {
    @Test
    fun prefersMatchingSkills() {
        val job = job("1", "Acme", "Android", "https://a/1").copy(description = "Kotlin Android Docker CI/CD")
        val high = HeuristicScorer.score(job, listOf("Kotlin", "Android", "Docker"), "Built Android apps in Kotlin with Docker", "")
        val low = HeuristicScorer.score(job, listOf("Kotlin", "Android", "Docker"), "Sales manager", "")
        assertEquals(high.fit, low.fit)
        assertTrue(high.resume > low.resume)
    }
}

class ResumeParserTest {
    private val sample = """
        Jane Patel
        Bengaluru, India
        jane.patel@email.com
        +91 98765 43210
        https://github.com/janepatel

        SKILLS
        Kotlin, Android, Docker, CI/CD

        EXPERIENCE
        Staff Android Engineer at Acme, 2020-2024
        Built Android apps in Kotlin.

        EDUCATION
        B.Tech Computer Science
    """.trimIndent()

    @Test
    fun extractsNameEmailSkills() {
        val p = ResumeParser.parse(sample)
        assertEquals("Jane Patel", p.fullName)
        assertEquals("jane.patel@email.com", p.email)
        assertTrue(p.skills.contains("Kotlin"))
        assertEquals("janepatel", p.githubUsername)
        assertTrue(p.experience.contains("Acme"))
    }

    @Test
    fun discoverLockedUntilOnboardingConfirmed() {
        val p = com.runanywhere.jobagent.data.StoredProfile(
            fullName = "Jane Patel",
            email = "jane.patel@email.com",
            location = "Bengaluru",
            skills = "Kotlin, Android",
            resumeText = sample,
        )
        assertTrue(ProfileCompleteness.missing(p).isEmpty())
        assertFalse(ProfileCompleteness.canDiscover(p))
        assertTrue(ProfileCompleteness.canDiscover(p.copy(onboardingComplete = true)))
    }

    @Test
    fun mergeKeepsUserEdits() {
        val base = com.runanywhere.jobagent.data.StoredProfile(fullName = "Keep Me", email = "")
        val extracted = com.runanywhere.jobagent.data.StoredProfile(fullName = "From Resume", email = "a@b.co")
        val merged = ResumeParser.mergeBlanks(base, extracted)
        assertEquals("Keep Me", merged.fullName)
        assertEquals("a@b.co", merged.email)
    }
}

private fun job(id: String, company: String, title: String, url: String) = NormalizedJob(
    id = id,
    source = "test",
    sourceId = id,
    company = company,
    title = title,
    location = "Remote",
    workMode = WorkMode.REMOTE,
    salaryMin = null,
    salaryMax = null,
    salaryCurrency = null,
    postedAtMillis = null,
    description = "A role",
    applyUrl = url,
)
