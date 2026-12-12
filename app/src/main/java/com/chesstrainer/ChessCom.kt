package com.chesstrainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class RawGame(val pgn: String, val timeClass: String, val white: String, val black: String)

class ChessCom(private val http: OkHttpClient = OkHttpClient()) {
    private fun get(url: String): JSONObject {
        val req = Request.Builder().url(url).header("User-Agent", "ChessTrainer/0.1 (android)").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("chess.com ${r.code} for $url")
            return JSONObject(r.body!!.string())
        }
    }
    suspend fun recentGames(user: String, months: Int = 2): List<RawGame> = withContext(Dispatchers.IO) {
        val archives = get("https://api.chess.com/pub/player/${user.lowercase()}/games/archives").getJSONArray("archives")
        val urls = (0 until archives.length()).map { archives.getString(it) }.takeLast(months)
        urls.flatMap { u ->
            val g = get(u).getJSONArray("games")
            (0 until g.length()).map { g.getJSONObject(it) }
                .filter { it.optString("rules") == "chess" && it.has("pgn") }
                .map { RawGame(it.getString("pgn"), it.optString("time_class"),
                    it.getJSONObject("white").getString("username"), it.getJSONObject("black").getString("username")) }
        }.reversed()
    }
}
