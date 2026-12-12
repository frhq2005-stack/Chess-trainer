package com.chesstrainer
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.pgn.PgnHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class OpeningReport(val text: List<String>, val leaky: Set<String>)

/** Compares the first 24 plies of your games with your repertoire, then lets Stockfish judge each deviation. */
object OpeningScan {
    private class Dev(val fen: String, val played: String, val book: String, val k: Int) { var count = 0 }
    private class Stat { var games = 0; var inBook = 0; var opp = 0; val mine = mutableMapOf<String, Dev>() }

    private fun after(fen: String, uci: String): String? = runCatching {
        val b = Board(); b.loadFromFen(fen)
        b.doMove(b.legalMoves().first { it.toString() == uci }); b.fen
    }.getOrNull()

    suspend fun scan(sf: Stockfish, games: List<RawGame>, user: String, cache: File, lines: List<Line>): OpeningReport {
        val stats = lines.associate { it.name to Stat() }
        val outside = mutableMapOf<String, Int>()
        for (g in games) {
            val moves = runCatching {
                withContext(Dispatchers.IO) {
                    val f = File.createTempFile("o", ".pgn", cache); f.writeText(g.pgn)
                    val h = PgnHolder(f.path); h.loadPgn(); f.delete()
                    h.games.first().also { it.loadMoveText() }.halfMoves.map { it.toString() }.take(24)
                }
            }.getOrNull() ?: continue
            val color = if (g.white.equals(user, true)) "w" else "b"
            fun prefix(l: Line) = l.uci.zip(moves).takeWhile { it.first == it.second }.size
            val best = lines.filter { it.color == color }.maxByOrNull { prefix(it) }
            val k = best?.let { prefix(it) } ?: 0
            if (best == null || k == 0) {
                val key = moves.take(2).joinToString(" "); outside[key] = (outside[key] ?: 0) + 1; continue
            }
            val s = stats.getValue(best.name); s.games++
            if (k >= best.uci.size) s.inBook++
            else if (k < moves.size) {
                if ((k % 2 == 0) == (color == "w")) {
                    val fen = Repertoire.fenAt(best.uci, k)
                    s.mine.getOrPut(fen + moves[k]) { Dev(fen, moves[k], best.uci[k], k) }.count++
                } else s.opp++
            }
        }
        /** (loss of your move, loss of the book move) in cp versus the engine's best, or null if not evaluable. */
        suspend fun losses(d: Dev): Pair<Int, Int>? {
            val top = sf.evaluate(d.fen, 12).cp
            val p = after(d.fen, d.played)?.let { sf.evaluate(it, 12).cp } ?: return null
            val b = after(d.fen, d.book)?.let { sf.evaluate(it, 12).cp } ?: return null
            return (top + p).coerceAtLeast(0) to (top + b).coerceAtLeast(0)
        }
        val text = mutableListOf<String>(); val leaky = mutableSetOf<String>()
        stats.entries.filter { it.value.games > 0 }
            .sortedByDescending { e -> e.value.mine.values.sumOf { it.count } }.forEach { (n, s) ->
                val sb = StringBuilder("$n: ${s.games} games, ${s.inBook} in book, you left book ${s.mine.values.sumOf { it.count }}x, opponent left ${s.opp}x")
                for (d in s.mine.values.sortedByDescending { it.count }.take(2)) {
                    val v = losses(d)
                    val verdict = when {
                        v == null -> "not evaluated"
                        v.first <= 30 -> "fine alternative (loses ${v.first} cp)"
                        else -> { leaky += n; "real mistake (loses ${v.first} cp, book loses ${v.second} cp)" }
                    }
                    sb.append("\nmove ${d.k / 2 + 1}: you played ${d.played} ${d.count}x, book ${d.book}: $verdict")
                }
                text += sb.toString()
            }
        outside.entries.sortedByDescending { it.value }.take(3).forEach {
            text += "Not covered by your repertoire (${it.value}x): ${it.key}. Consider adding a line." }
        return OpeningReport(text, leaky)
    }
}
