package com.runanywhere.jobagent.github

import com.runanywhere.jobagent.logic.EvidenceItem
import com.runanywhere.jobagent.logic.EvidenceSource
import com.runanywhere.jobagent.net.HttpJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object GitHubImporter {
    suspend fun import(username: String, token: String): List<EvidenceItem> = withContext(Dispatchers.IO) {
        if (username.isBlank()) return@withContext emptyList()
        val headers = if (token.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer $token")
        val user = JSONObject(HttpJson.get("https://api.github.com/users/${username.trim()}", headers))
        val items = mutableListOf<EvidenceItem>()
        items += EvidenceItem(
            id = "gh-profile",
            source = EvidenceSource.GITHUB,
            title = "GitHub profile ${user.optString("login")}",
            text = listOf(
                user.optString("name"),
                user.optString("bio"),
                "public repos=${user.optInt("public_repos")}",
                user.optString("blog"),
                user.optString("company"),
            ).filter { it.isNotBlank() }.joinToString("\n"),
            tags = listOf("github", "profile"),
        )
        val repos = JSONArray(HttpJson.get("https://api.github.com/users/${username.trim()}/repos?per_page=30&sort=updated", headers))
        val picked = (0 until repos.length()).map { repos.getJSONObject(it) }
            .filter { !it.optBoolean("fork") }
            .sortedByDescending { it.optInt("stargazers_count") }
            .take(8)
        for (repo in picked) {
            val name = repo.optString("name")
            val full = repo.optString("full_name")
            val desc = repo.optString("description")
            val lang = repo.optString("language")
            val topics = repo.optJSONArray("topics")
            val topicList = if (topics == null) emptyList() else (0 until topics.length()).map { topics.optString(it) }
            var extra = ""
            runCatching {
                val langs = JSONObject(HttpJson.get("https://api.github.com/repos/$full/languages", headers))
                extra += "languages=" + langs.keys().asSequence().joinToString(",") + "\n"
            }
            runCatching {
                val readme = JSONObject(HttpJson.get("https://api.github.com/repos/$full/readme", headers))
                val b64 = readme.optString("content").replace("\n", "")
                if (b64.isNotBlank()) {
                    val decoded = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                    extra += String(decoded, Charsets.UTF_8).take(2500)
                }
            }
            val signals = mutableListOf<String>()
            runCatching {
                HttpJson.get("https://api.github.com/repos/$full/contents/.github/workflows", headers)
                signals += "github-actions"
            }
            runCatching {
                HttpJson.get("https://api.github.com/repos/$full/contents/Dockerfile", headers)
                signals += "dockerfile"
            }
            runCatching {
                HttpJson.get("https://api.github.com/repos/$full/contents/docker-compose.yml", headers)
                signals += "docker-compose"
            }
            items += EvidenceItem(
                id = "gh-repo-$name",
                source = EvidenceSource.GITHUB,
                title = "Repo $full",
                text = listOf(desc, "primary=$lang", extra, "signals=${signals.joinToString()}").joinToString("\n"),
                tags = listOfNotNull(lang.lowercase().ifBlank { null }) + topicList + signals + listOf("github", "repo"),
            )
        }
        items
    }
}
