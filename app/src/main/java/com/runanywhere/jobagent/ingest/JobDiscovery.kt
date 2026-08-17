package com.runanywhere.jobagent.ingest

import com.runanywhere.jobagent.logic.AtsBoard
import com.runanywhere.jobagent.logic.JobDedupe
import com.runanywhere.jobagent.logic.JobNormalizer
import com.runanywhere.jobagent.logic.NormalizedJob
import com.runanywhere.jobagent.logic.Watchlist
import com.runanywhere.jobagent.net.HttpJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject

object JobDiscovery {
    suspend fun discover(extraBoardsRaw: String, includeFeeds: Boolean = true): DiscoveryResult = coroutineScope {
        val boards = Watchlist.defaultBoards + Watchlist.parseUserSlugs(extraBoardsRaw)
        val gate = Semaphore(6)
        val errors = mutableListOf<String>()
        val jobs = mutableListOf<NormalizedJob>()
        val boardJobs = boards.map { board ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    runCatching { fetchBoard(board) }.onFailure { errors += "${board.company}: ${it.message}" }.getOrDefault(emptyList())
                }
            }
        }.awaitAll().flatten()
        jobs += boardJobs
        if (includeFeeds) {
            jobs += runCatching { fetchRemotive() }.onFailure { errors += "Remotive: ${it.message}" }.getOrDefault(emptyList())
            jobs += runCatching { fetchRemoteOk() }.onFailure { errors += "RemoteOK: ${it.message}" }.getOrDefault(emptyList())
            jobs += runCatching { fetchJobicy() }.onFailure { errors += "Jobicy: ${it.message}" }.getOrDefault(emptyList())
        }
        val merged = JobDedupe.merge(emptyList(), jobs)
        DiscoveryResult(merged, errors.toList(), boards.size)
    }

    fun ingestUrl(url: String, htmlOrText: String): NormalizedJob {
        return JobNormalizer.fromSharedDocument(url, "", "", htmlOrText)
    }

    private fun fetchBoard(board: AtsBoard): List<NormalizedJob> {
        return when (board.kind) {
            "greenhouse" -> {
                val body = HttpJson.get("https://boards-api.greenhouse.io/v1/boards/${board.slug}/jobs?content=true")
                JobNormalizer.fromGreenhouse(board.company, JSONObject(body))
            }
            "lever" -> {
                val body = HttpJson.get("https://api.lever.co/v0/postings/${board.slug}?mode=json")
                JobNormalizer.fromLever(board.company, JSONArray(body))
            }
            "ashby" -> {
                val body = HttpJson.get("https://api.ashbyhq.com/posting-api/job-board/${board.slug}?includeCompensation=true")
                JobNormalizer.fromAshby(board.company, JSONObject(body))
            }
            else -> emptyList()
        }
    }

    private fun fetchRemotive(): List<NormalizedJob> {
        val body = HttpJson.get("https://remotive.com/api/remote-jobs?limit=50")
        return JobNormalizer.fromRemotive(JSONObject(body))
    }

    private fun fetchRemoteOk(): List<NormalizedJob> {
        val body = HttpJson.get("https://remoteok.com/api")
        return JobNormalizer.fromRemoteOk(JSONArray(body))
    }

    private fun fetchJobicy(): List<NormalizedJob> {
        val body = HttpJson.get("https://jobicy.com/api/v2/remote-jobs?count=50")
        return JobNormalizer.fromJobicy(JSONObject(body))
    }
}

data class DiscoveryResult(
    val jobs: List<NormalizedJob>,
    val errors: List<String>,
    val boardsQueried: Int,
)
