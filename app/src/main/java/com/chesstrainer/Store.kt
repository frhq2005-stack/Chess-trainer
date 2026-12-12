package com.chesstrainer
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object Store {
    private fun f(c: Context) = File(c.filesDir, "mistakes.json")
    fun save(c: Context, ms: List<Mistake>) {
        val a = JSONArray()
        ms.forEach { a.put(JSONObject().put("fen", it.fen).put("played", it.played).put("best", it.best)
            .put("loss", it.loss).put("phase", it.phase)) }
        f(c).writeText(a.toString())
    }
    fun load(c: Context): List<Mistake> = runCatching {
        val a = JSONArray(f(c).readText())
        (0 until a.length()).map { val o = a.getJSONObject(it)
            Mistake(o.getString("fen"), o.getString("played"), o.getString("best"), o.getInt("loss"), o.getString("phase")) }
    }.getOrDefault(emptyList())
}
