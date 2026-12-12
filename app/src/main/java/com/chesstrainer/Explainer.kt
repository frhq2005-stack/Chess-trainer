package com.chesstrainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class Explainer(private val apiKey: () -> String, private val http: OkHttpClient = OkHttpClient()) {
    suspend fun explain(fen: String, played: String, best: String, lossCp: Int, humanLikely: String? = null): String =
        withContext(Dispatchers.IO) {
            val prompt = "Chess position (FEN): $fen\nPlayed: $played\nStockfish best: $best\n" +
                "Centipawn loss: $lossCp\n" + (humanLikely?.let { "Most common human move at this level: $it\n" } ?: "") +
                "Explain in under 120 words the idea behind the best move and why the played move is weaker. " +
                "Name the concept (tactic, control, king safety, structure). Do not invent lines; use only moves given."
            val body = JSONObject().put("model", "claude-sonnet-5-5").put("max_tokens", 400)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            val req = Request.Builder().url("https://api.anthropic.com/v1/messages")
                .header("x-api-key", apiKey()).header("anthropic-version", "2023-06-01")
                .post(body.toString().toRequestBody("application/json".toMediaType())).build()
            http.newCall(req).execute().use { r ->
                val txt = r.body!!.string()
                if (!r.isSuccessful) error("LLM ${r.code}: $txt")
                JSONObject(txt).getJSONArray("content").getJSONObject(0).getString("text")
            }
        }
}
