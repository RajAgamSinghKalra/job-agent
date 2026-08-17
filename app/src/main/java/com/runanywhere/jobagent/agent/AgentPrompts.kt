package com.runanywhere.jobagent.agent

import org.json.JSONArray
import org.json.JSONObject

object AgentSchemas {
    val scoreJob: JSONObject = JSONObject(
        """
        {
          "type": "object",
          "properties": {
            "fit": { "type": "integer" },
            "resume": { "type": "integer" },
            "interest": { "type": "integer" },
            "matched_skills": { "type": "array", "items": { "type": "string" } },
            "missing_skills": { "type": "array", "items": { "type": "string" } },
            "relevant_projects": { "type": "array", "items": { "type": "string" } },
            "why": { "type": "string" },
            "worthwhile": { "type": "boolean" }
          },
          "required": ["fit", "resume", "interest", "matched_skills", "missing_skills", "relevant_projects", "why", "worthwhile"]
        }
        """.trimIndent(),
    )

    val tailor: JSONObject = JSONObject(
        """
        {
          "type": "object",
          "properties": {
            "tailored_resume": { "type": "string" },
            "original_score": { "type": "integer" },
            "optimized_score": { "type": "integer" },
            "changes": { "type": "array", "items": { "type": "string" } },
            "github_callouts": { "type": "array", "items": { "type": "string" } },
            "evidence_ids": { "type": "array", "items": { "type": "string" } }
          },
          "required": ["tailored_resume", "original_score", "optimized_score", "changes", "github_callouts", "evidence_ids"]
        }
        """.trimIndent(),
    )

    val extractProfile: JSONObject = JSONObject(
        """
        {
          "type": "object",
          "properties": {
            "fullName": { "type": "string" },
            "email": { "type": "string" },
            "phone": { "type": "string" },
            "location": { "type": "string" },
            "skills": { "type": "string" },
            "experience": { "type": "string" },
            "education": { "type": "string" },
            "githubUsername": { "type": "string" },
            "portfolioUrl": { "type": "string" },
            "objective": { "type": "string" },
            "preferredRoles": { "type": "string" },
            "workAuth": { "type": "string" }
          },
          "required": ["fullName", "email", "phone", "location", "skills", "experience", "education", "githubUsername", "portfolioUrl", "objective", "preferredRoles", "workAuth"]
        }
        """.trimIndent(),
    )

    val packet: JSONObject = JSONObject(
        """
        {
          "type": "object",
          "properties": {
            "contact_answers": { "type": "array", "items": { "type": "string" } },
            "screening_answers": { "type": "array", "items": { "type": "string" } },
            "needs_user_input": { "type": "array", "items": { "type": "string" } },
            "cover_note": { "type": "string" }
          },
          "required": ["contact_answers", "screening_answers", "needs_user_input", "cover_note"]
        }
        """.trimIndent(),
    )

    fun strings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }
}

object AgentPrompts {
    const val SCORE_SYSTEM = """You are a local career agent. Reason only over FACTS in the user profile, GitHub evidence, and the job listing.
Never invent employers, degrees, skills, or projects.
Return JSON only.
Scores are 0-100:
- fit: how well the person actually satisfies the job using evidence
- resume: how well the CURRENT resume communicates that fit
- interest: how likely they want it given preferences and swipe memory
If salary is missing, ignore salary rather than guessing.
Label nothing as fact unless it appears in evidence ids."""

    const val TAILOR_SYSTEM = """You rewrite a resume for ONE job.
Rules:
- NEVER fabricate experience, employers, dates, degrees, skills, or GitHub work.
- You may reorder, emphasize, and reword only what evidence supports.
- Every new claim must be supportable by an evidence id.
- If GitHub shows CI/CD, Docker, etc. that the resume undersells, you MAY surface that — only if evidence contains it.
- If a job requires a skill with no evidence, leave it missing. Do not add it.
Return JSON only."""

    const val EXTRACT_PROFILE_SYSTEM = """Extract a professional profile from the resume text.
Use only facts written in the resume. If a field is not present, return an empty string.
skills and preferredRoles are comma-separated.
githubUsername is the handle only, no URL.
Never invent employers, degrees, or contact details.
Return JSON only."""

    const val PACKET_SYSTEM = """Prepare factual application answers from the profile.
Do not answer demographic/protected questions (race, gender, disability, veteran) unless the profile explicitly stores that answer.
If information is missing, put a question in needs_user_input.
Never tell the user you submitted anything.
Return JSON only."""
}
