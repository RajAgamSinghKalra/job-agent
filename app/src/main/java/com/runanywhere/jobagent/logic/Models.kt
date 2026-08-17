package com.runanywhere.jobagent.logic

enum class EvidenceSource { PROFILE, GITHUB, JOB, INFERENCE }

enum class WorkMode { REMOTE, HYBRID, ONSITE, UNKNOWN }

enum class EmploymentKind { FULL_TIME, PART_TIME, CONTRACT, INTERNSHIP, TEMPORARY, UNKNOWN }

enum class Seniority { INTERN, JUNIOR, MID, SENIOR, STAFF, MANAGER, UNKNOWN }

enum class JobFamily {
    ENGINEERING, AI_ML, ANDROID, DATA, PRODUCT, DESIGN, SALES, MARKETING, SUPPORT, OPERATIONS, OTHER
}

enum class SwipeAction { NONE, LEFT, RIGHT, UP, HIDE_COMPANY }

enum class ApplicationStatus {
    DRAFT,
    PREPARED,
    AWAITING_APPROVAL,
    OPENED,
    APPLIED,
    INTERVIEW,
    REJECTED,
    OFFER,
    NO_RESPONSE,
}

data class JobScores(
    val fit: Int = 0,
    val resume: Int = 0,
    val interest: Int = 0,
    val matchedSkills: List<String> = emptyList(),
    val missingSkills: List<String> = emptyList(),
    val relevantProjects: List<String> = emptyList(),
    val why: String = "",
    val worthwhile: Boolean = false,
    val constraintFail: String? = null,
    val scoredBy: String = "heuristic",
)

data class NormalizedJob(
    val id: String,
    val source: String,
    val sourceId: String,
    val company: String,
    val title: String,
    val location: String,
    val workMode: WorkMode,
    val salaryMin: Int?,
    val salaryMax: Int?,
    val salaryCurrency: String?,
    val postedAtMillis: Long?,
    val description: String,
    val applyUrl: String,
    val department: String = "",
)

data class UserConstraints(
    val location: String = "",
    val locations: List<String> = emptyList(),
    val remoteOk: Boolean = true,
    val hybridOk: Boolean = true,
    val onsiteOk: Boolean = false,
    val salaryMin: Int? = null,
    val salaryMax: Int? = null,
    val salaryCurrency: String = "USD",
    val includeUnspecifiedPay: Boolean = true,
    val fullTimeOk: Boolean = true,
    val partTimeOk: Boolean = true,
    val contractOk: Boolean = true,
    val internshipOk: Boolean = true,
    val temporaryOk: Boolean = true,
    val includeUnspecifiedHours: Boolean = true,
    val jobFamilies: List<JobFamily> = emptyList(),
    val seniorityLevels: List<Seniority> = emptyList(),
    val includeUnspecifiedSeniority: Boolean = true,
    val postedWithinDays: Int = 0,
    val workAuth: String = "",
    val avoidCompanies: List<String> = emptyList(),
    val avoidSectors: List<String> = emptyList(),
    val preferredRoles: List<String> = emptyList(),
)

data class EvidenceItem(
    val id: String,
    val source: EvidenceSource,
    val title: String,
    val text: String,
    val tags: List<String> = emptyList(),
)

data class TailorResult(
    val tailoredResume: String,
    val originalScore: Int,
    val optimizedScore: Int,
    val changes: List<String>,
    val githubCallouts: List<String>,
    val flaggedClaims: List<String>,
    val evidenceIds: List<String>,
)
