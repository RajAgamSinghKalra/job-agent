package com.runanywhere.jobagent.agent

import com.runanywhere.jobagent.data.StoredProfile
import com.runanywhere.jobagent.logic.EvidenceItem
import com.runanywhere.jobagent.logic.EvidenceSource
import com.runanywhere.jobagent.logic.NormalizedJob

object EvidenceIndex {
    fun fromProfile(p: StoredProfile): List<EvidenceItem> {
        val items = mutableListOf<EvidenceItem>()
        if (p.resumeText.isNotBlank()) {
            items += EvidenceItem("prof-resume", EvidenceSource.PROFILE, "Master resume", p.resumeText, split(p.skills))
        }
        if (p.experience.isNotBlank()) {
            items += EvidenceItem("prof-exp", EvidenceSource.PROFILE, "Experience", p.experience, split(p.skills))
        }
        if (p.education.isNotBlank()) {
            items += EvidenceItem("prof-edu", EvidenceSource.PROFILE, "Education", p.education, emptyList())
        }
        if (p.skills.isNotBlank()) {
            items += EvidenceItem("prof-skills", EvidenceSource.PROFILE, "Skills", p.skills, split(p.skills))
        }
        items += EvidenceItem(
            "prof-prefs",
            EvidenceSource.PROFILE,
            "Constraints and preferences",
            buildString {
                appendLine("location=${p.location}")
                appendLine("auth=${p.workAuth}")
                appendLine("salaryMin=${p.salaryMin} ${p.salaryCurrency}")
                appendLine("remote=${p.remoteOk} hybrid=${p.hybridOk} onsite=${p.onsiteOk}")
                appendLine("roles=${p.preferredRoles}")
                appendLine("industries=${p.preferredIndustries}")
                appendLine("avoidCompanies=${p.avoidCompanies}")
                appendLine("avoidSectors=${p.avoidSectors}")
                appendLine("objective=${p.objective}")
                appendLine("learned=${p.preferenceBrief}")
            },
            emptyList(),
        )
        return items
    }

    fun retrieve(job: NormalizedJob, evidence: List<EvidenceItem>, limit: Int = 10): List<EvidenceItem> {
        val q = "${job.title} ${job.description}".lowercase()
        return evidence.sortedByDescending { item ->
            val blob = "${item.title} ${item.text} ${item.tags.joinToString()}".lowercase()
            q.split(Regex("[^a-z0-9+#]+")).filter { it.length > 2 }.toSet().count { blob.contains(it) }
        }.take(limit)
    }

    fun compact(items: List<EvidenceItem>, textLimit: Int = 400): String = items.joinToString("\n\n") { item ->
        "[${item.id} | ${item.source}] ${item.title}\n${item.text.take(textLimit)}"
    }

    private fun split(s: String) = s.split(",", "\n").map { it.trim() }.filter { it.isNotBlank() }
}
