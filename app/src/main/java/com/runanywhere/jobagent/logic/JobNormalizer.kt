package com.runanywhere.jobagent.logic

import org.json.JSONArray
import org.json.JSONObject

object JobNormalizer {
    fun fromGreenhouse(companyHint: String, json: JSONObject): List<NormalizedJob> {
        val jobs = json.optJSONArray("jobs") ?: return emptyList()
        val out = ArrayList<NormalizedJob>(jobs.length())
        for (i in 0 until jobs.length()) {
            val j = jobs.getJSONObject(i)
            val title = j.optString("title")
            val loc = j.optJSONObject("location")?.optString("name").orEmpty()
            val url = j.optString("absolute_url")
            val content = HtmlText.strip(j.optString("content"))
            val company = companyHint.ifBlank {
                j.optJSONArray("offices")?.optJSONObject(0)?.optString("name").orEmpty()
            }
            val id = j.opt("id")?.toString().orEmpty()
            val posted = parseMillis(j.optString("updated_at").ifBlank { j.optString("first_published") })
            val blob = "$title $loc $content"
            val (min, max, cur) = HtmlText.extractSalary(blob)
            out += NormalizedJob(
                id = JobIds.of("greenhouse", id, company, title, url),
                source = "greenhouse",
                sourceId = id,
                company = company.ifBlank { companyHint },
                title = title,
                location = loc,
                workMode = HtmlText.detectWorkMode(blob, loc),
                salaryMin = min,
                salaryMax = max,
                salaryCurrency = cur,
                postedAtMillis = posted,
                description = content,
                applyUrl = url,
                department = j.optJSONArray("departments")?.optJSONObject(0)?.optString("name").orEmpty(),
            )
        }
        return out
    }

    fun fromLever(companyHint: String, array: JSONArray): List<NormalizedJob> {
        val out = ArrayList<NormalizedJob>(array.length())
        for (i in 0 until array.length()) {
            val j = array.getJSONObject(i)
            val title = j.optString("text")
            val cats = j.optJSONObject("categories")
            val loc = cats?.optString("location").orEmpty()
            val commitment = cats?.optString("commitment").orEmpty()
            val url = j.optString("hostedUrl").ifBlank { j.optString("applyUrl") }
            val desc = HtmlText.strip(j.optString("descriptionPlain").ifBlank { j.optString("description") })
            val company = j.optJSONObject("categories")?.optString("team").orEmpty().ifBlank { companyHint }
            val id = j.optString("id")
            val posted = j.optLong("createdAt").takeIf { it > 0 }
            val blob = "$title $loc $commitment $desc"
            val (min, max, cur) = HtmlText.extractSalary(blob)
            out += NormalizedJob(
                id = JobIds.of("lever", id, companyHint, title, url),
                source = "lever",
                sourceId = id,
                company = companyHint.ifBlank { company },
                title = title,
                location = loc,
                workMode = HtmlText.detectWorkMode(blob, loc),
                salaryMin = min,
                salaryMax = max,
                salaryCurrency = cur,
                postedAtMillis = posted,
                description = desc,
                applyUrl = url,
                department = cats?.optString("team").orEmpty(),
            )
        }
        return out
    }

    fun fromAshby(companyHint: String, json: JSONObject): List<NormalizedJob> {
        val jobs = json.optJSONArray("jobs") ?: return emptyList()
        val out = ArrayList<NormalizedJob>(jobs.length())
        for (i in 0 until jobs.length()) {
            val j = jobs.getJSONObject(i)
            val title = j.optString("title")
            val loc = j.optJSONObject("location")?.optString("locationName")
                ?: j.optString("locationName")
            val url = j.optString("jobUrl").ifBlank { j.optString("applyUrl") }
            val desc = HtmlText.strip(j.optString("descriptionHtml").ifBlank { j.optString("descriptionPlain") })
            val id = j.optString("id")
            val comp = j.optJSONObject("compensation")
            val min = comp?.optJSONObject("compensationTierSummary")?.let { null }
                ?: comp?.optInt("minValue")?.takeIf { it > 0 }
                ?: j.optJSONObject("compensation")?.optJSONArray("compensationTiers")?.optJSONObject(0)
                    ?.optInt("minValue")?.takeIf { it > 0 }
            val max = j.optJSONObject("compensation")?.optJSONArray("compensationTiers")?.optJSONObject(0)
                ?.optInt("maxValue")?.takeIf { it > 0 }
            val workplace = j.optString("workplaceType") + " " + loc + " " + desc
            out += NormalizedJob(
                id = JobIds.of("ashby", id, companyHint, title, url),
                source = "ashby",
                sourceId = id,
                company = companyHint,
                title = title,
                location = loc,
                workMode = HtmlText.detectWorkMode(workplace, loc),
                salaryMin = min,
                salaryMax = max,
                salaryCurrency = "USD",
                postedAtMillis = parseMillis(j.optString("publishedAt")),
                description = desc,
                applyUrl = url,
                department = j.optString("departmentName"),
            )
        }
        return out
    }

    fun fromRemotive(json: JSONObject): List<NormalizedJob> {
        val jobs = json.optJSONArray("jobs") ?: return emptyList()
        val out = ArrayList<NormalizedJob>(jobs.length())
        for (i in 0 until jobs.length()) {
            val j = jobs.getJSONObject(i)
            val title = j.optString("title")
            val company = j.optString("company_name")
            val url = j.optString("url")
            val loc = j.optString("candidate_required_location")
            val desc = HtmlText.strip(j.optString("description"))
            val id = j.opt("id")?.toString().orEmpty()
            val (min, max, cur) = HtmlText.extractSalary(j.optString("salary") + " " + desc)
            out += NormalizedJob(
                id = JobIds.of("remotive", id, company, title, url),
                source = "remotive",
                sourceId = id,
                company = company,
                title = title,
                location = loc.ifBlank { "Remote" },
                workMode = WorkMode.REMOTE,
                salaryMin = min,
                salaryMax = max,
                salaryCurrency = cur,
                postedAtMillis = parseMillis(j.optString("publication_date")),
                description = desc,
                applyUrl = url,
                department = j.optString("category"),
            )
        }
        return out
    }

    fun fromRemoteOk(array: JSONArray): List<NormalizedJob> {
        val out = ArrayList<NormalizedJob>()
        for (i in 0 until array.length()) {
            val j = array.optJSONObject(i) ?: continue
            if (i == 0 && !j.has("position") && !j.has("title")) continue
            val title = j.optString("position").ifBlank { j.optString("title") }
            if (title.isBlank()) continue
            val company = j.optString("company")
            val url = j.optString("url")
            val loc = j.optString("location").ifBlank { "Remote" }
            val desc = HtmlText.strip(j.optString("description"))
            val id = j.opt("id")?.toString().orEmpty()
            val min = j.optInt("salary_min").takeIf { it > 0 }
            val max = j.optInt("salary_max").takeIf { it > 0 }
            out += NormalizedJob(
                id = JobIds.of("remoteok", id, company, title, url),
                source = "remoteok",
                sourceId = id,
                company = company,
                title = title,
                location = loc,
                workMode = WorkMode.REMOTE,
                salaryMin = min,
                salaryMax = max,
                salaryCurrency = "USD",
                postedAtMillis = j.optLong("date").takeIf { it > 0 }?.times(1000)
                    ?: j.optLong("epoch").takeIf { it > 0 }?.times(1000),
                description = desc,
                applyUrl = url,
                department = j.optJSONArray("tags")?.let { tags ->
                    (0 until tags.length()).joinToString(",") { tags.optString(it) }
                }.orEmpty(),
            )
        }
        return out
    }

    fun fromJobicy(json: JSONObject): List<NormalizedJob> {
        val jobs = json.optJSONArray("jobs") ?: return emptyList()
        val out = ArrayList<NormalizedJob>(jobs.length())
        for (i in 0 until jobs.length()) {
            val j = jobs.getJSONObject(i)
            val title = j.optString("jobTitle")
            val company = j.optString("companyName")
            val url = j.optString("url")
            val loc = j.optString("jobGeo")
            val desc = HtmlText.strip(j.optString("jobDescription"))
            val id = j.opt("id")?.toString().orEmpty()
            val min = j.optInt("salaryMin").takeIf { it > 0 }
            val max = j.optInt("salaryMax").takeIf { it > 0 }
            out += NormalizedJob(
                id = JobIds.of("jobicy", id, company, title, url),
                source = "jobicy",
                sourceId = id,
                company = company,
                title = title,
                location = loc.ifBlank { "Remote" },
                workMode = WorkMode.REMOTE,
                salaryMin = min,
                salaryMax = max,
                salaryCurrency = j.optString("salaryCurrency").ifBlank { "USD" },
                postedAtMillis = parseMillis(j.optString("pubDate")),
                description = desc,
                applyUrl = url,
                department = j.optString("jobIndustry"),
            )
        }
        return out
    }

    fun fromSharedDocument(url: String, titleHint: String, companyHint: String, body: String): NormalizedJob {
        val text = HtmlText.strip(body)
        val title = titleHint.ifBlank { guessTitle(text, url) }
        val company = companyHint.ifBlank { guessCompany(text, url) }
        val (min, max, cur) = HtmlText.extractSalary(text)
        return NormalizedJob(
            id = JobIds.of("share", url, company, title, url),
            source = "share",
            sourceId = JobIds.canonicalizeUrl(url),
            company = company,
            title = title,
            location = "",
            workMode = HtmlText.detectWorkMode(text),
            salaryMin = min,
            salaryMax = max,
            salaryCurrency = cur,
            postedAtMillis = System.currentTimeMillis(),
            description = text.take(20_000),
            applyUrl = url,
        )
    }

    private fun guessTitle(text: String, url: String): String {
        val first = text.lineSequence().map { it.trim() }.firstOrNull { it.length in 8..90 } ?: return url
        return first.take(90)
    }

    private fun guessCompany(text: String, url: String): String {
        Regex("(?i)about\\s+([A-Z][A-Za-z0-9.&\\- ]{2,40})").find(text)?.groupValues?.getOrNull(1)?.let { return it.trim() }
        return url.substringAfter("://").substringBefore("/").removePrefix("www.")
    }

    private fun parseMillis(raw: String): Long? {
        if (raw.isBlank()) return null
        raw.toLongOrNull()?.let { n -> return if (n < 10_000_000_000L) n * 1000 else n }
        return runCatching {
            java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli()
        }.getOrNull() ?: runCatching {
            java.time.LocalDate.parse(raw.take(10)).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrNull()
    }
}
