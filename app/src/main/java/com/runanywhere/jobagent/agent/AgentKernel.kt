package com.runanywhere.jobagent.agent

import com.runanywhere.jobagent.data.ApplicationRow
import com.runanywhere.jobagent.data.JobAgentStore
import com.runanywhere.jobagent.data.ResumeVersionRow
import com.runanywhere.jobagent.data.StoredJob
import com.runanywhere.jobagent.data.StoredProfile
import com.runanywhere.jobagent.github.GitHubImporter
import com.runanywhere.jobagent.inference.PcInferenceGateway
import com.runanywhere.jobagent.ingest.JobDiscovery
import com.runanywhere.jobagent.logic.ApplicationStatus
import com.runanywhere.jobagent.logic.ClaimChecker
import com.runanywhere.jobagent.logic.ConstraintFilter
import com.runanywhere.jobagent.logic.HeuristicScorer
import com.runanywhere.jobagent.logic.JobScores
import com.runanywhere.jobagent.logic.PreferenceMemory
import com.runanywhere.jobagent.logic.ProfileCompleteness
import com.runanywhere.jobagent.logic.ResumeDiff
import com.runanywhere.jobagent.logic.ResumeParser
import com.runanywhere.jobagent.logic.SwipeAction
import com.runanywhere.jobagent.logic.TailorResult
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

data class AgentStatus(
    val phase: String = "Idle",
    val detail: String = "",
    val discovered: Int = 0,
    val filteredOut: Int = 0,
    val inFeed: Int = 0,
    val prepared: Int = 0,
    val lastError: String = "",
    val sdkReady: Boolean = false,
    val busy: Boolean = false,
    val progressCurrent: Int = 0,
    val progressTotal: Int = 0,
)

class AgentKernel(private val store: JobAgentStore) {
    private val _status = MutableStateFlow(AgentStatus())
    val status: StateFlow<AgentStatus> = _status

    fun markSdk(ready: Boolean) {
        _status.update { it.copy(sdkReady = ready) }
    }

    suspend fun rebuildEvidence(profile: StoredProfile): Int {
        setPhase("Indexing evidence", "Profile + GitHub")
        val items = EvidenceIndex.fromProfile(profile).toMutableList()
        if (profile.githubUsername.isNotBlank()) {
            runCatching { items += GitHubImporter.import(profile.githubUsername, profile.githubToken) }
                .onFailure { _status.update { s -> s.copy(lastError = "GitHub: ${it.message}") } }
        }
        store.replaceEvidence(items)
        setPhase("Evidence ready", "${items.size} facts indexed")
        return items.size
    }

    suspend fun refreshCardFacts() {
        val profile = store.loadProfile()
        if (!ProfileCompleteness.canDiscover(profile)) return
        _status.update { it.copy(busy = true, phase = "Applying filters", detail = "Updating the feed") }
        try {
            val filtered = store.reapplyConstraints(store.constraintsOf(profile))
            val feed = store.feedJobs()
            _status.update {
                it.copy(
                    busy = false,
                    filteredOut = filtered,
                    inFeed = feed.size,
                    discovered = feed.size,
                    phase = "Ready",
                    detail = "$filtered constrained out · ${feed.size} in feed",
                    progressCurrent = 0,
                    progressTotal = 0,
                )
            }
            store.backfillRightSwipes()
            finalizeStuckDrafts()
            fillHeuristicScores(profile, feed.filter { it.scores.scoredBy.isBlank() || it.scores.why.isBlank() })
            refreshCounts()
        } catch (t: Throwable) {
            _status.update { it.copy(busy = false, lastError = t.message.orEmpty(), phase = "Failed") }
        }
    }

    suspend fun scan(includeFeeds: Boolean = true) {
        val profile = store.loadProfile()
        if (!ProfileCompleteness.canDiscover(profile)) {
            _status.update {
                it.copy(
                    busy = false,
                    phase = "Setup required",
                    detail = ProfileCompleteness.missing(profile).firstOrNull()?.hint ?: "Finish setup first",
                )
            }
            return
        }
        _status.update { it.copy(busy = true, lastError = "") }
        try {
            setPhase("Discovering", "Public ATS boards + feeds")
            val result = JobDiscovery.discover(profile.extraBoards, includeFeeds)
            store.upsertJobs(result.jobs)
            store.repairJobFacts()
            val constraints = store.constraintsOf(profile)
            val filtered = store.reapplyConstraints(constraints)
            val afterFetch = store.feedJobs()
            _status.update {
                it.copy(
                    discovered = result.jobs.size,
                    filteredOut = filtered,
                    inFeed = afterFetch.size,
                    lastError = result.errors.take(4).joinToString(" · "),
                    phase = "Scoring",
                    detail = if (afterFetch.isEmpty()) "No jobs passed filters" else "${afterFetch.size} in feed",
                    busy = false,
                )
            }
            scorePending(profile, limit = 8)
            val feed = store.feedJobs()
            maybeAutopilot(profile, feed)
            _status.update {
                it.copy(
                    discovered = result.jobs.size,
                    filteredOut = filtered,
                    inFeed = feed.size,
                    lastError = result.errors.take(4).joinToString(" · "),
                    phase = "Ready",
                    detail = "${result.jobs.size} found · $filtered constrained out · ${feed.size} in feed",
                    busy = false,
                    progressCurrent = 0,
                    progressTotal = 0,
                )
            }
        } catch (t: Throwable) {
            _status.update { it.copy(busy = false, lastError = t.message.orEmpty(), phase = "Failed") }
        }
    }

    suspend fun ingestShared(url: String, body: String) {
        val profile = store.loadProfile()
        if (!ProfileCompleteness.canDiscover(profile)) {
            _status.update {
                it.copy(
                    busy = false,
                    phase = "Setup required",
                    detail = "Finish your resume profile before adding jobs.",
                )
            }
            return
        }
        val job = JobDiscovery.ingestUrl(url, body)
        store.upsertJobs(listOf(job))
        val fail = ConstraintFilter.evaluate(job, store.constraintsOf(profile))
        if (fail != null) store.markConstraintFails(job.id, fail)
        else scoreOne(store.jobById(job.id) ?: return, profile)
        refreshCounts()
    }

    suspend fun applyFilters() {
        val profile = store.loadProfile()
        _status.update { it.copy(busy = true, phase = "Applying filters", detail = "") }
        try {
            val filtered = store.reapplyConstraints(store.constraintsOf(profile))
            val feed = store.feedJobs()
            _status.update {
                it.copy(
                    busy = false,
                    filteredOut = filtered,
                    inFeed = feed.size,
                    phase = "Ready",
                    detail = "$filtered constrained out · ${feed.size} in feed",
                )
            }
        } catch (t: Throwable) {
            _status.update { it.copy(busy = false, lastError = t.message.orEmpty(), phase = "Failed") }
        }
    }

    suspend fun extractFromResume(text: String, existing: StoredProfile): StoredProfile {
        setPhase("Reading resume", "Filling your profile")
        val heuristic = ResumeParser.parse(text)
        var merged = ResumeParser.mergeBlanks(existing.copy(resumeText = text.take(40_000)), heuristic)
        val health = PcInferenceGateway.health()
        if (health.reachable) {
            val json = runCatching {
                PcInferenceGateway.chatJson(
                    AgentPrompts.EXTRACT_PROFILE_SYSTEM,
                    "RESUME:\n${text.take(6_000)}",
                    "extract_profile",
                    AgentSchemas.extractProfile,
                    900,
                    0.1f,
                )
            }.getOrNull()
            if (json != null) {
                val fromModel = StoredProfile(
                    fullName = json.optString("fullName"),
                    email = json.optString("email"),
                    phone = json.optString("phone"),
                    location = json.optString("location"),
                    skills = json.optString("skills"),
                    experience = json.optString("experience"),
                    education = json.optString("education"),
                    githubUsername = json.optString("githubUsername"),
                    portfolioUrl = json.optString("portfolioUrl"),
                    objective = json.optString("objective"),
                    preferredRoles = json.optString("preferredRoles"),
                    workAuth = json.optString("workAuth"),
                    resumeText = text.take(40_000),
                )
                merged = ResumeParser.mergeBlanks(merged, fromModel)
            }
        }
        store.saveProfile(merged)
        rebuildEvidence(merged)
        setPhase("Ready", "Review your profile")
        return merged
    }

    suspend fun swipe(jobId: String, action: SwipeAction) {
        val row = store.jobById(jobId) ?: return
        store.setSwipe(jobId, action)
        if (action == SwipeAction.RIGHT) readyWithFallback(row)
        if (action == SwipeAction.HIDE_COMPANY) store.hideCompany(row.job.company)
        val profile = store.loadProfile()
        val brief = PreferenceMemory.fold(profile.preferenceBrief, action, row.job.title, row.job.company, row.job.workMode, row.scores.why)
        store.saveProfile(profile.copy(preferenceBrief = brief))
        refreshCounts()
    }

    suspend fun finalizeStuckDrafts() {
        val profile = store.loadProfile()
        for (app in store.applications().filter { it.status == ApplicationStatus.DRAFT }) {
            val stored = store.jobById(app.jobId)
            if (stored != null) {
                readyWithFallback(stored, app)
            } else {
                val packet = fallbackPacket(profile, app.company, app.title, app.applyUrl)
                store.saveApplication(
                    app.copy(
                        status = ApplicationStatus.AWAITING_APPROVAL,
                        packetJson = packet.toString(),
                        needsInput = AgentSchemas.strings(packet.optJSONArray("needs_user_input")).joinToString("\n"),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    suspend fun prepare(jobId: String): ApplicationRow? {
        val stored = store.jobById(jobId) ?: return null
        val profile = store.loadProfile()
        val existing = readyWithFallback(stored)
        _status.update { it.copy(busy = false, phase = "Preparing application", detail = stored.job.title) }
        return try {
            val tailor = tailorResume(stored, profile)
            val resumeId = UUID.randomUUID().toString()
            store.saveResume(
                ResumeVersionRow(
                    id = resumeId,
                    jobId = jobId,
                    originalText = profile.resumeText,
                    tailoredText = tailor.tailoredResume,
                    originalScore = tailor.originalScore,
                    optimizedScore = tailor.optimizedScore,
                    diffJson = JSONArray(tailor.changes).toString(),
                    flagged = JSONArray(tailor.flaggedClaims).toString(),
                    createdAt = System.currentTimeMillis(),
                ),
            )
            val packet = draftPacket(stored, profile, tailor)
            val locked = existing.status in setOf(
                ApplicationStatus.APPLIED,
                ApplicationStatus.INTERVIEW,
                ApplicationStatus.REJECTED,
                ApplicationStatus.OFFER,
                ApplicationStatus.NO_RESPONSE,
                ApplicationStatus.OPENED,
            )
            val app = existing.copy(
                company = stored.job.company,
                title = stored.job.title,
                resumeVersionId = resumeId,
                applyUrl = stored.job.applyUrl,
                status = if (locked) existing.status else ApplicationStatus.AWAITING_APPROVAL,
                packetJson = packet.toString(),
                needsInput = AgentSchemas.strings(packet.optJSONArray("needs_user_input")).joinToString("\n"),
                updatedAt = System.currentTimeMillis(),
            )
            store.saveApplication(app)
            _status.update { it.copy(busy = false, phase = "Packet ready", detail = "Waiting for your approval — will not submit") }
            refreshCounts()
            app
        } catch (t: Throwable) {
            readyWithFallback(stored, store.applicationForJob(jobId) ?: existing)
            _status.update { it.copy(busy = false, lastError = PcInferenceGateway.friendlyError(t), phase = "Packet ready") }
            store.applicationForJob(jobId) ?: existing
        }
    }

    suspend fun scorePending(profile: StoredProfile, limit: Int) {
        fillHeuristicScores(profile, store.feedJobs())
        refreshCounts()
        val ranked = store.feedJobs()
            .filter { it.scores.scoredBy == "heuristic" || it.scores.scoredBy.isBlank() }
            .sortedByDescending { it.scores.fit }
            .take(limit)
        if (ranked.isEmpty()) return
        val useLlm = PcInferenceGateway.health().reachable
        if (!useLlm) return
        for ((i, row) in ranked.withIndex()) {
            _status.update {
                it.copy(
                    phase = "Scoring",
                    detail = "Ranking ${i + 1} of ${ranked.size} · ${row.job.title}",
                    progressCurrent = i,
                    progressTotal = ranked.size,
                    inFeed = store.feedJobs().size,
                )
            }
            scoreOne(store.jobById(row.job.id) ?: row, profile, true)
        }
        refreshCounts()
    }

    private suspend fun fillHeuristicScores(profile: StoredProfile, rows: List<StoredJob>) {
        val skills = profile.skills.split(",", "\n").map { it.trim() }.filter { it.isNotBlank() }
        val need = rows.filter { it.scores.scoredBy.isBlank() || it.scores.why.isBlank() }
        if (need.isEmpty()) return
        val updates = need.map { row ->
            row.job.id to HeuristicScorer.score(row.job, skills, profile.resumeText, profile.preferenceBrief)
        }
        store.saveScoresBatch(updates)
    }

    private suspend fun scoreOne(row: StoredJob, profile: StoredProfile, useLlm: Boolean? = null) {
        val skills = profile.skills.split(",", "\n").map { it.trim() }.filter { it.isNotBlank() }
        var scores = HeuristicScorer.score(row.job, skills, profile.resumeText, profile.preferenceBrief)
        val llm = useLlm ?: PcInferenceGateway.health().reachable
        if (llm) {
            val evidence = EvidenceIndex.retrieve(row.job, store.allEvidence(), 6)
                .filter { it.id != "prof-resume" }
            val user = buildString {
                appendLine("OBJECTIVE: ${profile.objective.take(400)}")
                appendLine("PREFERENCES:\n${profile.preferenceBrief.take(400)}")
                appendLine("SKILLS: ${profile.skills.take(500)}")
                appendLine("RESUME:\n${profile.resumeText.take(1800)}")
                appendLine("EVIDENCE:\n${EvidenceIndex.compact(evidence)}")
                appendLine("JOB FACTS: company=${row.job.company} title=${row.job.title} location=${row.job.location} mode=${row.job.workMode} salary=${row.job.salaryMin}-${row.job.salaryMax} ${row.job.salaryCurrency}")
                appendLine("JOB DESCRIPTION:\n${row.job.description.take(2200)}")
            }
            val json = runCatching {
                PcInferenceGateway.chatJson(AgentPrompts.SCORE_SYSTEM, user, "score_job", AgentSchemas.scoreJob, 400)
            }.getOrNull()
            if (json != null) {
                scores = JobScores(
                    fit = json.optInt("fit").coerceIn(0, 100),
                    resume = json.optInt("resume").coerceIn(0, 100),
                    interest = json.optInt("interest").coerceIn(0, 100),
                    matchedSkills = AgentSchemas.strings(json.optJSONArray("matched_skills")),
                    missingSkills = AgentSchemas.strings(json.optJSONArray("missing_skills")),
                    relevantProjects = AgentSchemas.strings(json.optJSONArray("relevant_projects")),
                    why = json.optString("why"),
                    worthwhile = json.optBoolean("worthwhile"),
                    scoredBy = "model",
                )
            }
        }
        store.saveScores(row.job.id, scores)
    }

    private suspend fun readyWithFallback(row: StoredJob, existing: ApplicationRow? = null): ApplicationRow {
        val profile = store.loadProfile()
        val base = existing ?: store.applicationForJob(row.job.id) ?: store.ensureApplication(row)
        val locked = base.status in setOf(
            ApplicationStatus.APPLIED,
            ApplicationStatus.INTERVIEW,
            ApplicationStatus.REJECTED,
            ApplicationStatus.OFFER,
            ApplicationStatus.NO_RESPONSE,
            ApplicationStatus.OPENED,
        )
        if (locked) return base
        val hasPacket = base.packetJson.length > 8 && base.packetJson != "{}"
        if (base.status != ApplicationStatus.DRAFT && hasPacket) return base
        val packet = fallbackPacket(profile, row.job.company, row.job.title, row.job.applyUrl, row.job)
        val app = base.copy(
            company = row.job.company,
            title = row.job.title,
            applyUrl = row.job.applyUrl,
            status = ApplicationStatus.AWAITING_APPROVAL,
            packetJson = packet.toString(),
            needsInput = AgentSchemas.strings(packet.optJSONArray("needs_user_input")).joinToString("\n"),
            updatedAt = System.currentTimeMillis(),
        )
        store.saveApplication(app)
        return app
    }

    private fun fallbackPacket(
        profile: StoredProfile,
        company: String,
        title: String,
        applyUrl: String,
        job: com.runanywhere.jobagent.logic.NormalizedJob? = null,
    ): JSONObject = JSONObject().apply {
        put(
            "contact_answers",
            JSONArray(
                listOf(
                    "Name: ${profile.fullName}",
                    "Email: ${profile.email}",
                    "Phone: ${profile.phone}",
                    "Location: ${profile.location}",
                ).filter { it.substringAfter(": ").isNotBlank() },
            ),
        )
        put(
            "screening_answers",
            JSONArray(
                listOfNotNull(
                    profile.workAuth.takeIf { it.isNotBlank() }?.let { "Work authorization: $it" },
                    job?.workMode?.let { "Work mode: $it" },
                ),
            ),
        )
        put("needs_user_input", JSONArray(listOf("Confirm salary expectation", "Confirm start date")))
        put("cover_note", "Packet for $title at $company. Opening the apply page does not submit.")
        put("apply_url", applyUrl)
    }

    private suspend fun tailorResume(stored: StoredJob, profile: StoredProfile): TailorResult {
        val evidence = store.allEvidence()
        val retrieved = EvidenceIndex.retrieve(stored.job, evidence, 6)
        val lexicon = ClaimChecker.lexicon(evidence, profile.skills.split(",", "\n"))
        val heuristic = HeuristicScorer.score(
            stored.job,
            profile.skills.split(",", "\n").map { it.trim() }.filter { it.isNotBlank() },
            profile.resumeText,
            profile.preferenceBrief,
        )
        val health = PcInferenceGateway.health()
        val json = if (health.reachable) {
            val user = buildString {
                appendLine("CURRENT RESUME:\n${profile.resumeText.take(2200)}")
                appendLine("EVIDENCE (cite ids):\n${EvidenceIndex.compact(retrieved, 160)}")
                appendLine("JOB: ${stored.job.title} @ ${stored.job.company}")
                appendLine(stored.job.description.take(1600))
            }
            PcInferenceGateway.chatJson(AgentPrompts.TAILOR_SYSTEM, user, "tailor_resume", AgentSchemas.tailor, 400, 0.2f)
        } else null
        val tailoredRaw = json?.optString("tailored_resume").orEmpty().ifBlank { profile.resumeText }
        val jdSkills = HeuristicScorer.extractJdSkills(stored.job.description.lowercase())
        val flags = ClaimChecker.flaggedClaims(tailoredRaw, lexicon, jdSkills)
        val cleaned = ClaimChecker.stripUnsupportedSkills(tailoredRaw, flags)
        val original = json?.optInt("original_score")?.takeIf { it > 0 } ?: heuristic.resume
        val optimized = json?.optInt("optimized_score")?.takeIf { it > 0 } ?: (original + 8).coerceAtMost(95)
        return TailorResult(
            tailoredResume = cleaned,
            originalScore = original,
            optimizedScore = if (flags.isNotEmpty()) optimized.coerceAtMost(original + 5) else optimized,
            changes = AgentSchemas.strings(json?.optJSONArray("changes")).ifEmpty { ResumeDiff.summarize(profile.resumeText, cleaned) },
            githubCallouts = AgentSchemas.strings(json?.optJSONArray("github_callouts")),
            flaggedClaims = flags,
            evidenceIds = AgentSchemas.strings(json?.optJSONArray("evidence_ids")),
        )
    }

    private suspend fun draftPacket(stored: StoredJob, profile: StoredProfile, tailor: TailorResult): JSONObject {
        val fallback = fallbackPacket(profile, stored.job.company, stored.job.title, stored.job.applyUrl, stored.job)
        val health = PcInferenceGateway.health()
        if (health.reachable) {
            val user = buildString {
                appendLine("PROFILE name=${profile.fullName} email=${profile.email} phone=${profile.phone} location=${profile.location} auth=${profile.workAuth}")
                appendLine("EXPERIENCE:\n${profile.experience.take(800)}")
                appendLine("EDUCATION:\n${profile.education.take(400)}")
                appendLine("RESUME:\n${tailor.tailoredResume.take(1600)}")
                appendLine("JOB:\n${stored.job.title} ${stored.job.company}\n${stored.job.description.take(1600)}")
            }
            PcInferenceGateway.chatJson(AgentPrompts.PACKET_SYSTEM, user, "apply_packet", AgentSchemas.packet, 350)?.let { return it }
        }
        return fallback
    }

    private suspend fun maybeAutopilot(profile: StoredProfile, feed: List<StoredJob>) {
        if (!profile.autopilotEnabled) return
        val candidates = feed.filter {
            it.scores.fit >= profile.autopilotFit &&
                it.scores.interest >= profile.autopilotInterest &&
                it.swipe == SwipeAction.NONE
        }.take(3)
        for (row in candidates) {
            store.setSwipe(row.job.id, SwipeAction.RIGHT)
            prepare(row.job.id)
        }
    }

    private suspend fun refreshCounts() {
        val feed = store.feedJobs()
        val apps = store.applications()
        _status.update {
            it.copy(inFeed = feed.size, prepared = apps.count { a -> a.status == ApplicationStatus.AWAITING_APPROVAL || a.status == ApplicationStatus.PREPARED })
        }
    }

    private fun setPhase(phase: String, detail: String) {
        _status.update { it.copy(phase = phase, detail = detail) }
    }
}
