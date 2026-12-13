package com.chesstrainer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class LlmProvider(val label: String) {
    ANTHROPIC("Anthropic"),
    OPENAI("OpenAI-compatible")
}

data class LlmSettings(
    val provider: LlmProvider = LlmProvider.ANTHROPIC,
    val apiKey: String = "",
    val model: String = "",
    val baseUrl: String = ""
) {
    val ready: Boolean get() = apiKey.isNotBlank()

    fun modelOrDefault(): String = model.ifBlank {
        if (provider == LlmProvider.ANTHROPIC) "claude-sonnet-4-5" else "gpt-4.1-mini"
    }

    fun baseUrlOrDefault(): String = baseUrl.ifBlank {
        if (provider == LlmProvider.ANTHROPIC) "https://api.anthropic.com" else "https://api.openai.com/v1"
    }
}

/** The coach answers with this shape so the UI can label each explanation instead of dumping a wall of text. */
data class CoachExplanation(
    val headline: String = "",
    val bestIdea: String = "",
    val playedIdea: String = "",
    val allows: String = "",
    val prevents: String = "",
    val future: String = "",
    val raw: String = ""
) {
    val structured: Boolean
        get() = headline.isNotBlank() || bestIdea.isNotBlank() || playedIdea.isNotBlank() ||
            allows.isNotBlank() || prevents.isNotBlank() || future.isNotBlank()
}

class LlmClient(
    private val settings: LlmSettings,
    baseHttp: OkHttpClient = OkHttpClient()
) {
    private val http = baseHttp.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun complete(system: String, user: String): String = withContext(Dispatchers.IO) {
        if (!settings.ready) error("Add an API key in Settings first.")
        val request = when (settings.provider) {
            LlmProvider.ANTHROPIC -> anthropicRequest(system, user)
            LlmProvider.OPENAI -> openAiRequest(system, user)
        }
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull()
                error("${settings.provider.label} HTTP ${response.code}: ${detail?.takeIf { it.isNotBlank() } ?: body.take(300)}")
            }
            when (settings.provider) {
                LlmProvider.ANTHROPIC -> anthropicText(body)
                LlmProvider.OPENAI -> openAiText(body)
            }
        }
    }

    private fun anthropicRequest(system: String, user: String): Request {
        val body = JSONObject()
            .put("model", settings.modelOrDefault())
            .put("max_tokens", 900)
            .put("temperature", 0.2)
            .put("system", system)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", user)))
        val base = settings.baseUrlOrDefault().trimEnd('/')
        val url = if (base.endsWith("/v1")) "$base/messages" else "$base/v1/messages"
        return Request.Builder().url(url)
            .header("x-api-key", settings.apiKey)
            .header("anthropic-version", "2023-06-01")
            .header("content-type", "application/json")
            .header("user-agent", "ChessTrainer/0.2 (android)")
            .post(body.toString().toRequestBody(JSON))
            .build()
    }

    private fun openAiRequest(system: String, user: String): Request {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", user))
        val body = JSONObject()
            .put("model", settings.modelOrDefault())
            .put("max_tokens", 900)
            .put("temperature", 0.2)
            .put("messages", messages)
        val base = settings.baseUrlOrDefault().trimEnd('/')
        val url = if (base.endsWith("/v1")) "$base/chat/completions" else "$base/v1/chat/completions"
        return Request.Builder().url(url)
            .header("authorization", "Bearer ${settings.apiKey}")
            .header("content-type", "application/json")
            .header("user-agent", "ChessTrainer/0.2 (android)")
            .post(body.toString().toRequestBody(JSON))
            .build()
    }

    private fun anthropicText(body: String): String {
        val content = JSONObject(body).optJSONArray("content") ?: error("Anthropic returned no content")
        val text = buildString {
            for (i in 0 until content.length()) {
                val block = content.optJSONObject(i) ?: continue
                if (block.optString("type", "text") == "text") append(block.optString("text"))
            }
        }.trim()
        if (text.isEmpty()) error("Anthropic returned an empty explanation")
        return text
    }

    private fun openAiText(body: String): String {
        val choice = JSONObject(body).optJSONArray("choices")?.optJSONObject(0)
            ?: error("The OpenAI-compatible server returned no choices")
        val content = choice.optJSONObject("message")?.opt("content")
        val text = when (content) {
            is String -> content
            is JSONArray -> buildString {
                for (i in 0 until content.length()) {
                    append(content.optJSONObject(i)?.optString("text").orEmpty())
                }
            }
            else -> ""
        }.trim()
        if (text.isEmpty()) error("The model returned an empty explanation")
        return text
    }

    companion object {
        private val JSON = "application/json".toMediaType()
    }
}

object CoachResponse {
    /** Accepts a clean JSON object, a fenced JSON block, or plain prose from a model that ignored the format request. */
    fun parse(raw: String): CoachExplanation {
        val cleaned = raw.trim()
            .removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            .removeSuffix("```").trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start >= 0 && end > start) {
            runCatching {
                val o = JSONObject(cleaned.substring(start, end + 1))
                val out = CoachExplanation(
                    headline = o.optString("headline").trim(),
                    bestIdea = o.optString("bestIdea").trim(),
                    playedIdea = o.optString("playedIdea").trim(),
                    allows = o.optString("allows").trim(),
                    prevents = o.optString("prevents").trim(),
                    future = o.optString("future").trim()
                )
                if (out.structured) return out
            }
        }
        return CoachExplanation(raw = cleaned)
    }
}
