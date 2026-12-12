package com.chesstrainer
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.pgn.PgnHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class Bucket { var moves = 0; var loss = 0L; var blunders = 0
    val avgLoss get() = if (moves == 0) 0.0 else loss.toDouble() / moves }

class Profile { val buckets = sortedMapOf<String, Bucket>()
    fun add(key: String, loss: Int) { val b = buckets.getOrPut(key) { Bucket() }
        b.moves++; b.loss += loss; if (loss >= 200) b.blunders++ } }

data class Mistake(val fen: String, val played: String, val best: String, val loss: Int, val phase: String)

object Analyzer {
    private val clk = Regex("""\[%clk (\d+):(\d+):(\d+(?:\.\d+)?)\]""")

    /** Loss of move i = eval(before, mover POV) + eval(after, opponent POV). Returns your mistakes (loss >= 100 cp). */
    suspend fun analyze(sf: Stockfish, g: RawGame, user: String, cache: File, depth: Int, into: Profile): List<Mistake> {
        val game = withContext(Dispatchers.IO) {
            val f = File.createTempFile("g", ".pgn", cache); f.writeText(g.pgn)
            val h = PgnHolder(f.path); h.loadPgn(); f.delete()
            h.games.first().also { it.loadMoveText() }
        }
        val mine = if (g.white.equals(user, true)) 0 else 1
        val moves = game.halfMoves.toList()
        val board = Board(); val fens = mutableListOf(board.fen)
        for (m in moves) { board.doMove(m); fens += board.fen }
        val clocks = clk.findAll(g.pgn).map {
            it.groupValues[1].toInt() * 3600 + it.groupValues[2].toInt() * 60 + it.groupValues[3].toDouble() }.toList()
        val evals = fens.dropLast(1).map { sf.evaluate(it, depth) } // skip final position (may be mate)
        val out = mutableListOf<Mistake>()
        for (i in 0 until moves.size - 1) {
            if (i % 2 != mine) continue
            val loss = (evals[i].cp + evals[i + 1].cp).coerceAtLeast(0)
            val pieces = fens[i].substringBefore(' ').count { it.isLetter() }
            val phase = if (i < 20) "opening" else if (pieces <= 12) "endgame" else "middlegame"
            into.add("phase:$phase", loss); into.add("time:${g.timeClass}", loss)
            if (clocks.getOrNull(i)?.let { it < 30.0 } == true) into.add("time:lowclock", loss)
            val played = moves[i].toString()
            if (loss >= 100 && played != evals[i].best) out += Mistake(fens[i], played, evals[i].best, loss, phase)
        }
        return out
    }

    fun plan(p: Profile): List<String> {
        val drills = mapOf("phase:opening" to "Opening repertoire review + first 10 moves",
            "phase:middlegame" to "Tactics, board control and attack/defense puzzles",
            "phase:endgame" to "Endgame technique and conversion drills")
        val lines = p.buckets.filter { it.key in drills && it.value.moves >= 10 }
            .entries.sortedByDescending { it.value.avgLoss }
            .map { "${drills[it.key]} (avg loss ${"%.0f".format(it.value.avgLoss)} cp, ${it.value.blunders} blunders)" }
        val low = p.buckets["time:lowclock"]?.takeIf { it.moves >= 10 }
        val extra = low?.let { listOf("Time management: under 30s you lose ${"%.0f".format(it.avgLoss)} cp per move on average") } ?: emptyList()
        return lines + extra
    }
}
