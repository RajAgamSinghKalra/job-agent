package com.runanywhere.jobagent.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.runanywhere.jobagent.logic.ApplicationStatus
import com.runanywhere.jobagent.logic.ConstraintFilter
import com.runanywhere.jobagent.logic.EvidenceItem
import com.runanywhere.jobagent.logic.EvidenceSource
import com.runanywhere.jobagent.logic.JobFacts
import com.runanywhere.jobagent.logic.JobIds
import com.runanywhere.jobagent.logic.JobFamily
import com.runanywhere.jobagent.logic.JobFacets
import com.runanywhere.jobagent.logic.JobScores
import com.runanywhere.jobagent.logic.NormalizedJob
import com.runanywhere.jobagent.logic.Seniority
import com.runanywhere.jobagent.logic.SwipeAction
import com.runanywhere.jobagent.logic.UserConstraints
import com.runanywhere.jobagent.logic.WorkMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class StoredJob(
    val job: NormalizedJob,
    val scores: JobScores,
    val swipe: SwipeAction,
    val hiddenCompany: Boolean,
)

data class StoredProfile(
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val location: String = "",
    val workAuth: String = "",
    val salaryMin: Int? = null,
    val salaryCurrency: String = "USD",
    val remoteOk: Boolean = true,
    val hybridOk: Boolean = true,
    val onsiteOk: Boolean = false,
    val preferredRoles: String = "",
    val preferredIndustries: String = "",
    val avoidCompanies: String = "",
    val avoidSectors: String = "crypto, gambling",
    val skills: String = "",
    val experience: String = "",
    val education: String = "",
    val resumeText: String = "",
    val githubUsername: String = "",
    val githubToken: String = "",
    val portfolioUrl: String = "",
    val objective: String = "",
    val preferenceBrief: String = "",
    val extraBoards: String = "",
    val autopilotEnabled: Boolean = false,
    val autopilotFit: Int = 90,
    val autopilotInterest: Int = 85,
    val filterLocations: String = "",
    val salaryMax: Int? = null,
    val includeUnspecifiedPay: Boolean = true,
    val fullTimeOk: Boolean = true,
    val partTimeOk: Boolean = true,
    val contractOk: Boolean = true,
    val internshipOk: Boolean = true,
    val temporaryOk: Boolean = true,
    val includeUnspecifiedHours: Boolean = true,
    val jobFamilies: String = "",
    val seniorityLevels: String = "",
    val includeUnspecifiedSeniority: Boolean = true,
    val postedWithinDays: Int = 0,
    val onboardingComplete: Boolean = false,
)

data class ResumeVersionRow(
    val id: String,
    val jobId: String,
    val originalText: String,
    val tailoredText: String,
    val originalScore: Int,
    val optimizedScore: Int,
    val diffJson: String,
    val flagged: String,
    val createdAt: Long,
)

data class ApplicationRow(
    val id: String,
    val jobId: String,
    val company: String,
    val title: String,
    val resumeVersionId: String,
    val applyUrl: String,
    val status: ApplicationStatus,
    val packetJson: String,
    val needsInput: String,
    val createdAt: Long,
    val updatedAt: Long,
)

class JobAgentDb(context: Context) : SQLiteOpenHelper(context, "job_agent.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE profile (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                json TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE evidence (
                id TEXT PRIMARY KEY,
                source TEXT NOT NULL,
                title TEXT NOT NULL,
                text TEXT NOT NULL,
                tags TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE jobs (
                id TEXT PRIMARY KEY,
                source TEXT NOT NULL,
                source_id TEXT NOT NULL,
                company TEXT NOT NULL,
                title TEXT NOT NULL,
                location TEXT NOT NULL,
                work_mode TEXT NOT NULL,
                salary_min INTEGER,
                salary_max INTEGER,
                salary_currency TEXT,
                posted_at INTEGER,
                description TEXT NOT NULL,
                apply_url TEXT NOT NULL,
                department TEXT NOT NULL,
                fit INTEGER NOT NULL DEFAULT 0,
                resume_score INTEGER NOT NULL DEFAULT 0,
                interest INTEGER NOT NULL DEFAULT 0,
                matched TEXT NOT NULL DEFAULT '[]',
                missing TEXT NOT NULL DEFAULT '[]',
                projects TEXT NOT NULL DEFAULT '[]',
                why TEXT NOT NULL DEFAULT '',
                worthwhile INTEGER NOT NULL DEFAULT 0,
                constraint_fail TEXT,
                scored_by TEXT NOT NULL DEFAULT '',
                swipe TEXT NOT NULL DEFAULT 'NONE',
                hidden_company INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE resumes (
                id TEXT PRIMARY KEY,
                job_id TEXT NOT NULL,
                original_text TEXT NOT NULL,
                tailored_text TEXT NOT NULL,
                original_score INTEGER NOT NULL,
                optimized_score INTEGER NOT NULL,
                diff_json TEXT NOT NULL,
                flagged TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE applications (
                id TEXT PRIMARY KEY,
                job_id TEXT NOT NULL,
                company TEXT NOT NULL,
                title TEXT NOT NULL,
                resume_version_id TEXT NOT NULL,
                apply_url TEXT NOT NULL,
                status TEXT NOT NULL,
                packet_json TEXT NOT NULL,
                needs_input TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE TABLE kv (k TEXT PRIMARY KEY, v TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
}

class JobAgentStore(context: Context) {
    private val dbHelper = JobAgentDb(context.applicationContext)

    suspend fun loadProfile(): StoredProfile = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery("SELECT json FROM profile WHERE id = 1", null).use { c ->
            if (c.moveToFirst()) decodeProfile(c.getString(0)) else StoredProfile()
        }
    }

    suspend fun saveProfile(p: StoredProfile) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("id", 1)
            put("json", encodeProfile(p))
        }
        dbHelper.writableDatabase.insertWithOnConflict("profile", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun constraintsOf(p: StoredProfile) = UserConstraints(
        location = p.location,
        locations = locationFilters(p),
        remoteOk = p.remoteOk,
        hybridOk = p.hybridOk,
        onsiteOk = p.onsiteOk,
        salaryMin = p.salaryMin,
        salaryMax = p.salaryMax,
        salaryCurrency = p.salaryCurrency,
        includeUnspecifiedPay = p.includeUnspecifiedPay,
        fullTimeOk = p.fullTimeOk,
        partTimeOk = p.partTimeOk,
        contractOk = p.contractOk,
        internshipOk = p.internshipOk,
        temporaryOk = p.temporaryOk,
        includeUnspecifiedHours = p.includeUnspecifiedHours,
        jobFamilies = splitCsv(p.jobFamilies).mapNotNull { raw ->
            runCatching { JobFamily.valueOf(raw) }.getOrNull()
        },
        seniorityLevels = splitCsv(p.seniorityLevels).mapNotNull { raw ->
            runCatching { Seniority.valueOf(raw) }.getOrNull()
        },
        includeUnspecifiedSeniority = p.includeUnspecifiedSeniority,
        postedWithinDays = p.postedWithinDays,
        workAuth = p.workAuth,
        avoidCompanies = splitCsv(p.avoidCompanies),
        avoidSectors = splitCsv(p.avoidSectors),
        preferredRoles = splitCsv(p.preferredRoles),
    )

    suspend fun replaceEvidence(items: List<EvidenceItem>) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("evidence", "source IN ('PROFILE','GITHUB')", null)
            for (item in items) {
                db.insertWithOnConflict(
                    "evidence",
                    null,
                    ContentValues().apply {
                        put("id", item.id)
                        put("source", item.source.name)
                        put("title", item.title)
                        put("text", item.text)
                        put("tags", JSONArray(item.tags).toString())
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun allEvidence(): List<EvidenceItem> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery("SELECT id, source, title, text, tags FROM evidence", null).use { c ->
            val out = ArrayList<EvidenceItem>()
            while (c.moveToNext()) {
                out += EvidenceItem(
                    id = c.getString(0),
                    source = EvidenceSource.valueOf(c.getString(1)),
                    title = c.getString(2),
                    text = c.getString(3),
                    tags = jsonStringList(c.getString(4)),
                )
            }
            out
        }
    }

    suspend fun upsertJobs(jobs: List<NormalizedJob>) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            for (job in jobs) {
                val existingId = existingJobId(db, job)
                if (existingId != null) {
                    db.update(
                        "jobs",
                        ContentValues().apply { putJobFields(job) },
                        "id = ?",
                        arrayOf(existingId),
                    )
                } else {
                    db.insert(
                        "jobs",
                        null,
                        ContentValues().apply {
                            put("id", job.id)
                            putJobFields(job)
                            put("swipe", SwipeAction.NONE.name)
                            put("hidden_company", 0)
                        },
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun existingJobId(db: SQLiteDatabase, job: NormalizedJob): String? {
        db.rawQuery("SELECT id FROM jobs WHERE id = ?", arrayOf(job.id)).use { if (it.moveToFirst()) return it.getString(0) }
        if (job.sourceId.isNotBlank()) {
            db.rawQuery(
                "SELECT id FROM jobs WHERE source = ? AND source_id = ?",
                arrayOf(job.source, job.sourceId),
            ).use { if (it.moveToFirst()) return it.getString(0) }
            return null
        }
        val url = JobIds.canonicalizeUrl(job.applyUrl)
        if (url.isBlank()) return null
        db.rawQuery("SELECT id FROM jobs WHERE apply_url = ?", arrayOf(job.applyUrl)).use {
            if (it.moveToFirst()) return it.getString(0)
        }
        return null
    }

    suspend fun repairJobFacts(): Int = withContext(Dispatchers.IO) {
        val rows = dbHelper.readableDatabase.rawQuery(
            "SELECT * FROM jobs WHERE description LIKE '%<%' OR description LIKE '%&nbsp%' OR company = location LIMIT 500",
            null,
        ).use { it.toStoredJobs() }
        if (rows.isEmpty()) return@withContext 0
        val db = dbHelper.writableDatabase
        var n = 0
        db.beginTransaction()
        try {
            for (row in rows) {
                val fixed = JobFacts.repair(row.job)
                if (fixed != row.job) {
                    db.update("jobs", ContentValues().apply { putJobFields(fixed) }, "id = ?", arrayOf(row.job.id))
                    n++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        n
    }

    suspend fun saveScoresBatch(updates: List<Pair<String, JobScores>>) = withContext(Dispatchers.IO) {
        if (updates.isEmpty()) return@withContext
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            for ((id, scores) in updates) {
                db.update(
                    "jobs",
                    ContentValues().apply {
                        put("fit", scores.fit)
                        put("resume_score", scores.resume)
                        put("interest", scores.interest)
                        put("matched", JSONArray(scores.matchedSkills).toString())
                        put("missing", JSONArray(scores.missingSkills).toString())
                        put("projects", JSONArray(scores.relevantProjects).toString())
                        put("why", scores.why)
                        put("worthwhile", if (scores.worthwhile) 1 else 0)
                        put("scored_by", scores.scoredBy)
                    },
                    "id = ?",
                    arrayOf(id),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun saveScores(id: String, scores: JobScores) = saveScoresBatch(listOf(id to scores))

    suspend fun setSwipe(id: String, action: SwipeAction) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply { put("swipe", action.name) }
        if (action == SwipeAction.HIDE_COMPANY) values.put("hidden_company", 1)
        dbHelper.writableDatabase.update("jobs", values, "id = ?", arrayOf(id))
    }

    suspend fun hideCompany(company: String) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.execSQL(
            "UPDATE jobs SET hidden_company = 1 WHERE lower(company) = lower(?)",
            arrayOf(company),
        )
    }

    suspend fun feedJobs(): List<StoredJob> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery(
            "SELECT * FROM jobs WHERE swipe = 'NONE' AND hidden_company = 0 AND constraint_fail IS NULL ORDER BY fit DESC, interest DESC LIMIT 120",
            null,
        ).use { it.toStoredJobs() }
    }

    suspend fun savedJobs(): List<StoredJob> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery(
            "SELECT * FROM jobs WHERE swipe = 'UP' ORDER BY fit DESC",
            null,
        ).use { it.toStoredJobs() }
    }

    suspend fun jobById(id: String): StoredJob? = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery("SELECT * FROM jobs WHERE id = ?", arrayOf(id)).use {
            it.toStoredJobs().firstOrNull()
        }
    }

    suspend fun allJobs(): List<StoredJob> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery("SELECT * FROM jobs", null).use { it.toStoredJobs() }
    }

    suspend fun unscored(): List<StoredJob> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery(
            "SELECT * FROM jobs WHERE scored_by = '' AND swipe = 'NONE' AND hidden_company = 0 AND constraint_fail IS NULL",
            null,
        ).use { it.toStoredJobs() }
    }

    suspend fun markConstraintFails(id: String, reason: String) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.update(
            "jobs",
            ContentValues().apply { put("constraint_fail", reason) },
            "id = ?",
            arrayOf(id),
        )
    }

    suspend fun reapplyConstraints(constraints: UserConstraints): Int = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        var filtered = 0
        try {
            db.rawQuery(
                """
                SELECT id, company, title, location, work_mode, salary_min, salary_max, salary_currency,
                       department, substr(description,1,3500), posted_at FROM jobs
                """.trimIndent(),
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    val job = NormalizedJob(
                        id = c.getString(0),
                        source = "",
                        sourceId = "",
                        company = c.getString(1).orEmpty(),
                        title = c.getString(2).orEmpty(),
                        location = c.getString(3).orEmpty(),
                        workMode = runCatching { WorkMode.valueOf(c.getString(4).orEmpty()) }.getOrDefault(WorkMode.UNKNOWN),
                        salaryMin = if (c.isNull(5)) null else c.getInt(5),
                        salaryMax = if (c.isNull(6)) null else c.getInt(6),
                        salaryCurrency = c.getString(7),
                        postedAtMillis = if (c.isNull(10)) null else c.getLong(10),
                        description = c.getString(9).orEmpty(),
                        applyUrl = "",
                        department = c.getString(8).orEmpty(),
                    )
                    val fail = ConstraintFilter.evaluate(job, constraints)
                    if (fail != null) filtered++
                    db.update(
                        "jobs",
                        ContentValues().apply {
                            if (fail == null) putNull("constraint_fail") else put("constraint_fail", fail)
                        },
                        "id = ?",
                        arrayOf(job.id),
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        filtered
    }

    suspend fun saveResume(row: ResumeVersionRow) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.insertWithOnConflict(
            "resumes",
            null,
            ContentValues().apply {
                put("id", row.id)
                put("job_id", row.jobId)
                put("original_text", row.originalText)
                put("tailored_text", row.tailoredText)
                put("original_score", row.originalScore)
                put("optimized_score", row.optimizedScore)
                put("diff_json", row.diffJson)
                put("flagged", row.flagged)
                put("created_at", row.createdAt)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    suspend fun latestResume(jobId: String): ResumeVersionRow? = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery(
            "SELECT * FROM resumes WHERE job_id = ? ORDER BY created_at DESC LIMIT 1",
            arrayOf(jobId),
        ).use { c ->
            if (!c.moveToFirst()) null else ResumeVersionRow(
                id = c.str("id"),
                jobId = c.str("job_id"),
                originalText = c.str("original_text"),
                tailoredText = c.str("tailored_text"),
                originalScore = c.int("original_score"),
                optimizedScore = c.int("optimized_score"),
                diffJson = c.str("diff_json"),
                flagged = c.str("flagged"),
                createdAt = c.long("created_at"),
            )
        }
    }

    suspend fun saveApplication(row: ApplicationRow) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.insertWithOnConflict(
            "applications",
            null,
            ContentValues().apply {
                put("id", row.id)
                put("job_id", row.jobId)
                put("company", row.company)
                put("title", row.title)
                put("resume_version_id", row.resumeVersionId)
                put("apply_url", row.applyUrl)
                put("status", row.status.name)
                put("packet_json", row.packetJson)
                put("needs_input", row.needsInput)
                put("created_at", row.createdAt)
                put("updated_at", row.updatedAt)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    suspend fun applications(): List<ApplicationRow> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery("SELECT * FROM applications ORDER BY updated_at DESC", null).use { c ->
            val out = ArrayList<ApplicationRow>()
            while (c.moveToNext()) out += c.toApplication()
            out
        }
    }

    suspend fun applicationForJob(jobId: String): ApplicationRow? = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery(
            "SELECT * FROM applications WHERE job_id = ? ORDER BY created_at DESC LIMIT 1",
            arrayOf(jobId),
        ).use { c ->
            if (!c.moveToFirst()) null else c.toApplication()
        }
    }

    suspend fun ensureApplication(job: StoredJob, status: ApplicationStatus = ApplicationStatus.DRAFT): ApplicationRow {
        applicationForJob(job.job.id)?.let { return it }
        val now = System.currentTimeMillis()
        val row = ApplicationRow(
            id = java.util.UUID.randomUUID().toString(),
            jobId = job.job.id,
            company = job.job.company,
            title = job.job.title,
            resumeVersionId = "",
            applyUrl = job.job.applyUrl,
            status = status,
            packetJson = "{}",
            needsInput = "",
            createdAt = now,
            updatedAt = now,
        )
        saveApplication(row)
        return row
    }

    suspend fun backfillRightSwipes(): Int = withContext(Dispatchers.IO) {
        val rights = dbHelper.readableDatabase.rawQuery(
            "SELECT * FROM jobs WHERE swipe = 'RIGHT'",
            null,
        ).use { it.toStoredJobs() }
        var n = 0
        for (row in rights) {
            if (applicationForJob(row.job.id) == null) {
                ensureApplication(row)
                n++
            }
        }
        n
    }

    suspend fun updateApplicationStatus(id: String, status: ApplicationStatus) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.update(
            "applications",
            ContentValues().apply {
                put("status", status.name)
                put("updated_at", System.currentTimeMillis())
            },
            "id = ?",
            arrayOf(id),
        )
    }

    suspend fun kv(key: String): String? = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery("SELECT v FROM kv WHERE k = ?", arrayOf(key)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }

    suspend fun setKv(key: String, value: String) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.insertWithOnConflict(
            "kv",
            null,
            ContentValues().apply {
                put("k", key)
                put("v", value)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    private fun ContentValues.putJobFields(job: NormalizedJob) {
        put("source", job.source)
        put("source_id", job.sourceId)
        put("company", job.company)
        put("title", job.title)
        put("location", job.location)
        put("work_mode", job.workMode.name)
        if (job.salaryMin != null) put("salary_min", job.salaryMin) else putNull("salary_min")
        if (job.salaryMax != null) put("salary_max", job.salaryMax) else putNull("salary_max")
        put("salary_currency", job.salaryCurrency)
        if (job.postedAtMillis != null) put("posted_at", job.postedAtMillis) else putNull("posted_at")
        put("description", job.description)
        put("apply_url", job.applyUrl)
        put("department", job.department)
    }

    private fun Cursor.toApplication(): ApplicationRow = ApplicationRow(
        id = str("id"),
        jobId = str("job_id"),
        company = str("company"),
        title = str("title"),
        resumeVersionId = str("resume_version_id"),
        applyUrl = str("apply_url"),
        status = runCatching { ApplicationStatus.valueOf(str("status")) }.getOrDefault(ApplicationStatus.DRAFT),
        packetJson = str("packet_json"),
        needsInput = str("needs_input"),
        createdAt = long("created_at"),
        updatedAt = long("updated_at"),
    )

    private fun Cursor.toStoredJobs(): List<StoredJob> {
        val out = ArrayList<StoredJob>()
        while (moveToNext()) {
            val job = NormalizedJob(
                id = str("id"),
                source = str("source"),
                sourceId = str("source_id"),
                company = str("company"),
                title = str("title"),
                location = str("location"),
                workMode = WorkMode.valueOf(str("work_mode")),
                salaryMin = intOrNull("salary_min"),
                salaryMax = intOrNull("salary_max"),
                salaryCurrency = str("salary_currency").ifBlank { null },
                postedAtMillis = longOrNull("posted_at"),
                description = str("description"),
                applyUrl = str("apply_url"),
                department = str("department"),
            )
            val scores = JobScores(
                fit = int("fit"),
                resume = int("resume_score"),
                interest = int("interest"),
                matchedSkills = jsonStringList(str("matched")),
                missingSkills = jsonStringList(str("missing")),
                relevantProjects = jsonStringList(str("projects")),
                why = str("why"),
                worthwhile = int("worthwhile") == 1,
                constraintFail = str("constraint_fail").ifBlank { null },
                scoredBy = str("scored_by"),
            )
            out += StoredJob(job, scores, SwipeAction.valueOf(str("swipe")), int("hidden_company") == 1)
        }
        return out
    }

    private fun encodeProfile(p: StoredProfile): String = JSONObject().apply {
        put("fullName", p.fullName)
        put("email", p.email)
        put("phone", p.phone)
        put("location", p.location)
        put("workAuth", p.workAuth)
        put("salaryMin", p.salaryMin ?: JSONObject.NULL)
        put("salaryCurrency", p.salaryCurrency)
        put("remoteOk", p.remoteOk)
        put("hybridOk", p.hybridOk)
        put("onsiteOk", p.onsiteOk)
        put("preferredRoles", p.preferredRoles)
        put("preferredIndustries", p.preferredIndustries)
        put("avoidCompanies", p.avoidCompanies)
        put("avoidSectors", p.avoidSectors)
        put("skills", p.skills)
        put("experience", p.experience)
        put("education", p.education)
        put("resumeText", p.resumeText)
        put("githubUsername", p.githubUsername)
        put("githubToken", p.githubToken)
        put("portfolioUrl", p.portfolioUrl)
        put("objective", p.objective)
        put("preferenceBrief", p.preferenceBrief)
        put("extraBoards", p.extraBoards)
        put("autopilotEnabled", p.autopilotEnabled)
        put("autopilotFit", p.autopilotFit)
        put("autopilotInterest", p.autopilotInterest)
        put("filterLocations", p.filterLocations)
        put("salaryMax", p.salaryMax ?: JSONObject.NULL)
        put("includeUnspecifiedPay", p.includeUnspecifiedPay)
        put("fullTimeOk", p.fullTimeOk)
        put("partTimeOk", p.partTimeOk)
        put("contractOk", p.contractOk)
        put("internshipOk", p.internshipOk)
        put("temporaryOk", p.temporaryOk)
        put("includeUnspecifiedHours", p.includeUnspecifiedHours)
        put("jobFamilies", p.jobFamilies)
        put("seniorityLevels", p.seniorityLevels)
        put("includeUnspecifiedSeniority", p.includeUnspecifiedSeniority)
        put("postedWithinDays", p.postedWithinDays)
        put("onboardingComplete", p.onboardingComplete)
    }.toString()

    private fun decodeProfile(raw: String): StoredProfile {
        val j = JSONObject(raw)
        return StoredProfile(
            fullName = j.optString("fullName"),
            email = j.optString("email"),
            phone = j.optString("phone"),
            location = j.optString("location"),
            workAuth = j.optString("workAuth"),
            salaryMin = if (j.isNull("salaryMin")) null else j.optInt("salaryMin"),
            salaryCurrency = j.optString("salaryCurrency", "USD"),
            remoteOk = j.optBoolean("remoteOk", true),
            hybridOk = j.optBoolean("hybridOk", true),
            onsiteOk = j.optBoolean("onsiteOk", false),
            preferredRoles = j.optString("preferredRoles"),
            preferredIndustries = j.optString("preferredIndustries"),
            avoidCompanies = j.optString("avoidCompanies"),
            avoidSectors = j.optString("avoidSectors"),
            skills = j.optString("skills"),
            experience = j.optString("experience"),
            education = j.optString("education"),
            resumeText = j.optString("resumeText"),
            githubUsername = j.optString("githubUsername"),
            githubToken = j.optString("githubToken"),
            portfolioUrl = j.optString("portfolioUrl"),
            objective = j.optString("objective"),
            preferenceBrief = j.optString("preferenceBrief"),
            extraBoards = j.optString("extraBoards"),
            autopilotEnabled = j.optBoolean("autopilotEnabled", false),
            autopilotFit = j.optInt("autopilotFit", 90),
            autopilotInterest = j.optInt("autopilotInterest", 85),
            filterLocations = j.optString("filterLocations"),
            salaryMax = if (j.isNull("salaryMax") || !j.has("salaryMax")) null else j.optInt("salaryMax"),
            includeUnspecifiedPay = j.optBoolean("includeUnspecifiedPay", true),
            fullTimeOk = j.optBoolean("fullTimeOk", true),
            partTimeOk = j.optBoolean("partTimeOk", true),
            contractOk = j.optBoolean("contractOk", true),
            internshipOk = j.optBoolean("internshipOk", true),
            temporaryOk = j.optBoolean("temporaryOk", true),
            includeUnspecifiedHours = j.optBoolean("includeUnspecifiedHours", true),
            jobFamilies = j.optString("jobFamilies"),
            seniorityLevels = j.optString("seniorityLevels"),
            includeUnspecifiedSeniority = j.optBoolean("includeUnspecifiedSeniority", true),
            postedWithinDays = j.optInt("postedWithinDays", 0),
            onboardingComplete = j.optBoolean("onboardingComplete", false),
        )
    }

    private fun splitCsv(s: String) = s.split(",", "\n").map { it.trim() }.filter { it.isNotBlank() && !it.equals("ANY", true) && it != "*" }

    private fun locationFilters(p: StoredProfile): List<String> {
        val raw = p.filterLocations.trim()
        if (raw.equals("ANY", ignoreCase = true) || raw == "*") return emptyList()
        val explicit = splitCsv(p.filterLocations).flatMap { JobFacets.canonicalPlaces(it) }.distinct()
        if (explicit.isNotEmpty()) return explicit
        return JobFacets.canonicalPlaces(p.location)
    }

    private fun jsonStringList(raw: String): List<String> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }

    private fun Cursor.str(col: String): String = getString(getColumnIndexOrThrow(col)) ?: ""
    private fun Cursor.int(col: String): Int = getInt(getColumnIndexOrThrow(col))
    private fun Cursor.long(col: String): Long = getLong(getColumnIndexOrThrow(col))
    private fun Cursor.intOrNull(col: String): Int? {
        val i = getColumnIndexOrThrow(col)
        return if (isNull(i)) null else getInt(i)
    }
    private fun Cursor.longOrNull(col: String): Long? {
        val i = getColumnIndexOrThrow(col)
        return if (isNull(i)) null else getLong(i)
    }
}
