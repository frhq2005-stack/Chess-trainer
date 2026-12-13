package com.chesstrainer

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.move.MoveList

/** Everything the model is allowed to reason about. Stockfish supplies the lines; the model only explains them. */
data class CoachFacts(
    val fen: String,
    val side: String,
    val phase: String,
    val played: String,
    val playedSan: String,
    val best: String,
    val bestSan: String,
    val lossCp: Int,
    val bestEvalCp: Int,
    val playedEvalCp: Int?,
    val bestLineSan: String,
    val replySan: String,
    val replyLineSan: String
)

object Coach {
    const val SYSTEM =
        "You are a precise, practical chess coach for a club player. " +
            "Use only the engine analysis supplied by the user. Never invent moves, variations, or tactical claims. " +
            "If the engine did not supply a line, say so instead of guessing. Refer to moves in SAN and name the pieces and squares involved."

    /** Runs Stockfish on the position and on the position after the played move, then returns the facts for the prompt. */
    suspend fun facts(sf: Stockfish, m: Mistake): CoachFacts {
        val before = sf.evaluate(m.fen, 16)
        val board = Board().also { it.loadFromFen(m.fen) }
        val playedMove = board.legalMoves().firstOrNull { it.toString() == m.played }
        var after: Stockfish.Eval? = null
        var afterFen = m.fen
        if (playedMove != null) {
            board.doMove(playedMove)
            afterFen = board.fen
            after = sf.evaluate(afterFen, 16)
        }
        val rawBestLine = before.pv.filter { it.length >= 4 }
        // Keep the supplied line only if it starts with the best move the Review screen shows.
        val bestLine = if (rawBestLine.firstOrNull() == m.best) {
            rawBestLine
        } else {
            m.best.takeIf { it.length >= 4 }?.let { listOf(it) }.orEmpty()
        }
        val replyLine = after?.pv.orEmpty().filter { it.length >= 4 }
        return CoachFacts(
            fen = m.fen,
            side = if (m.fen.split(' ').getOrNull(1) == "b") "Black" else "White",
            phase = m.phase,
            played = m.played,
            playedSan = sanOf(m.fen, m.played),
            best = m.best,
            bestSan = sanOf(m.fen, m.best),
            lossCp = m.loss,
            bestEvalCp = before.cp,
            playedEvalCp = after?.let { -it.cp },
            bestLineSan = sanLine(m.fen, bestLine),
            replySan = after?.best?.takeIf { it.length >= 4 && it != "(none)" }
                ?.let { sanOf(afterFen, it) }.orEmpty(),
            replyLineSan = sanLine(afterFen, replyLine)
        )
    }

    fun prompt(f: CoachFacts): String = buildString {
        appendLine("Explain this chess mistake to a club player. Use only the engine facts below.")
        appendLine()
        appendLine("POSITION")
        appendLine("FEN: ${f.fen}")
        appendLine("Side to move: ${f.side}")
        appendLine("Phase: ${f.phase}")
        appendLine("Played move: ${f.playedSan} (${f.played})")
        appendLine("Engine best move: ${f.bestSan} (${f.best})")
        appendLine("Centipawn loss: ${f.lossCp} (from ${f.side}'s point of view; 100+ is a real mistake)")
        appendLine("Evaluation after the best line: ${f.bestEvalCp} cp for ${f.side}")
        appendLine("Evaluation after the played move: ${f.playedEvalCp?.let { "$it cp for ${f.side}" } ?: "not available"}")
        appendLine()
        appendLine("ENGINE LINES")
        appendLine("Best move continuation: ${f.bestLineSan.ifBlank { "not available" }}")
        appendLine("Opponent's best reply to the played move: ${f.replySan.ifBlank { "not available" }}")
        appendLine("Opponent's continuation after the played move: ${f.replyLineSan.ifBlank { "not available" }}")
        appendLine()
        appendLine("Cover all five points:")
        appendLine("1. bestIdea: the concrete idea behind the best move and what it sets up.")
        appendLine("2. playedIdea: what the played move was trying to do and why it is weaker.")
        appendLine("3. allows: future possibilities the played move gives the opponent, using the engine reply.")
        appendLine("4. prevents: future possibilities the played move rules out or fails to secure for you; contrast with what the best move keeps under control.")
        appendLine("5. future: the next 2-3 moves or plans after the best move, and what the player should watch for.")
        appendLine("Be concrete: name pieces and squares. Explain ideas, not just evaluations. Stay under 220 words.")
        appendLine()
        appendLine("Return only a JSON object with these string fields:")
        appendLine("""{"headline":"...","bestIdea":"...","playedIdea":"...","allows":"...","prevents":"...","future":"..."}""")
    }

    private fun sanOf(fen: String, uci: String): String {
        if (uci.length < 4) return uci
        return runCatching {
            val board = Board().also { it.loadFromFen(fen) }
            val move = board.legalMoves().firstOrNull { it.toString() == uci } ?: return@runCatching uci
            val moves = MoveList(fen).also { it.add(move) }
            moves.toSanArray().firstOrNull() ?: uci
        }.getOrElse { uci }
    }

    /** Converts an engine PV (UCI) into numbered SAN, with correct numbering when the FEN starts on Black's move. */
    private fun sanLine(fen: String, uci: List<String>): String {
        if (uci.isEmpty()) return ""
        return runCatching {
            val board = Board().also { it.loadFromFen(fen) }
            val moves = MoveList(fen)
            for (u in uci) {
                val move = board.legalMoves().firstOrNull { it.toString() == u } ?: break
                moves.add(move)
                board.doMove(move)
            }
            if (moves.isEmpty()) return@runCatching uci.joinToString(" ")
            val san = moves.toSanArray()
            val parts = fen.split(' ')
            var number = parts.getOrNull(5)?.toIntOrNull() ?: 1
            val blackFirst = parts.getOrNull(1) == "b"
            buildString {
                san.forEachIndexed { i, text ->
                    val whiteMove = if (blackFirst) i % 2 == 1 else i % 2 == 0
                    if (whiteMove) append("$number. ") else if (i == 0) append("$number... ")
                    append(text).append(' ')
                    if (!whiteMove) number++
                }
            }.trim()
        }.getOrElse { uci.joinToString(" ") }
    }
}
