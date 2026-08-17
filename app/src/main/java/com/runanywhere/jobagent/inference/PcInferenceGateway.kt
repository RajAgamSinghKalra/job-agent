package com.runanywhere.jobagent.inference

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class HostHealth(
    val reachable: Boolean,
    val model: String = "",
    val error: String = "",
    val tokensPerSecond: Double = 0.0,
    val lastLatencyMs: Long = 0,
)

/**
 * Phone talks to the local inference host on loopback.
 */
object PcInferenceGateway {
    private val BASES = listOf("http://127.0.0.1:8080", "http://localhost:8080")
    private val JSON = "application/json".toMediaType()
    private val lastError = AtomicReference("")
    private val lastTps = AtomicLong(0)
    private val lastMs = AtomicLong(0)
    private val lastModel = AtomicReference("local")

    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile private var base: String = BASES.first()

    fun lastFailure(): String = lastError.get().orEmpty()
    fun lastTokensPerSec(): Double = lastTps.get() / 1000.0
    fun lastLatencyMs(): Long = lastMs.get()
    fun lastModelName(): String = lastModel.get()

    suspend fun health(): HostHealth = withContext(Dispatchers.IO) {
        repeat(3) { attempt ->
            for (candidate in BASES) {
                try {
                    val req = Request.Builder().url("$candidate/health").get().build()
                    val ok = client.newCall(req).execute().use { res ->
                        res.body?.close()
                        res.isSuccessful
                    }
                    if (ok) {
                        base = candidate
                        lastError.set("")
                        return@withContext HostHealth(
                            true,
                            model = "local",
                            tokensPerSecond = lastTokensPerSec(),
                            lastLatencyMs = lastLatencyMs(),
                        )
                    }
                } catch (t: Throwable) {
                    lastError.set(t.message ?: t.javaClass.simpleName)
                }
            }
            if (attempt < 2) Thread.sleep(400)
        }
        HostHealth(false, error = "Model offline")
    }

    suspend fun chatJson(
        systemPrompt: String,
        userPrompt: String,
        schemaName: String,
        schema: JSONObject,
        maxTokens: Int = 900,
        temperature: Float = 0.1f,
    ): JSONObject? = withContext(Dispatchers.IO) {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", userPrompt))
        val body = JSONObject().apply {
            put("messages", messages)
            put("max_tokens", maxTokens)
            put("temperature", temperature)
            put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
            put(
                "response_format",
                JSONObject()
                    .put("type", "json_schema")
                    .put(
                        "json_schema",
                        JSONObject()
                            .put("name", schemaName)
                            .put("schema", schema)
                            .put("strict", true),
                    ),
            )
        }
        val json = runCatching { post(body) }.getOrElse { t ->
            lastError.set(t.message ?: t.javaClass.simpleName)
            return@withContext null
        }
        val content = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "")
        parseJsonObject(content)
    }

    suspend fun chat(systemPrompt: String, userPrompt: String, maxTokens: Int, temperature: Float = 0.2f): String =
        withContext(Dispatchers.IO) {
            val messages = JSONArray()
                .put(JSONObject().put("role", "system").put("content", systemPrompt))
                .put(JSONObject().put("role", "user").put("content", userPrompt))
            val body = JSONObject().apply {
                put("messages", messages)
                put("max_tokens", maxTokens)
                put("temperature", temperature)
            }
            val json = post(body)
            json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "")
        }

    private fun post(body: JSONObject): JSONObject {
        val started = System.nanoTime()
        val request = Request.Builder()
            .url("$base/v1/chat/completions")
            .post(body.toString().toRequestBody(JSON))
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val elapsed = (System.nanoTime() - started) / 1_000_000
            lastMs.set(elapsed)
            if (!response.isSuccessful) {
                lastError.set("Inference ${response.code}: ${text.take(240)}")
                throw IOException(lastError.get())
            }
            val json = JSONObject(text)
            val usage = json.optJSONObject("usage")
            val completion = usage?.optInt("completion_tokens") ?: 0
            val timings = json.optJSONObject("timings")
            val tps = timings?.optDouble("predicted_per_second") ?: 0.0
            if (tps > 0) {
                lastTps.set((tps * 1000).toLong())
            } else if (completion > 0 && elapsed > 0) {
                lastTps.set(((completion * 1000.0) / (elapsed / 1000.0)).toLong())
            }
            lastError.set("")
            return json
        }
    }

    private fun parseJsonObject(content: String): JSONObject? {
        val trimmed = content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(trimmed.substring(start, end + 1)) }.getOrNull()
    }

    fun friendlyError(t: Throwable): String {
        val msg = t.message.orEmpty()
        if (msg.contains("Failed to connect") || t is java.net.ConnectException) {
            return "Model offline. Try again in a moment."
        }
        return msg.ifBlank { t.javaClass.simpleName }
    }
}
