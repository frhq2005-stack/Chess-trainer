package com.chesstrainer
import androidx.compose.ui.graphics.Color
import com.github.bhlangonijr.chesslib.Board

class Insight(val arrows: List<Arrow>, val note: String)

object Insights {
    private val BLUE = Color(0xFF64B5F6); private val LIGHT_GREEN = Color(0xFFA5D6A7); private val ORANGE = Color(0xFFFFB74D)

    /** Same position with the other side to move (a "null move"). Not valid when the side to move is in check. */
    private fun flip(fen: String): String {
        val p = fen.split(' ').toMutableList()
        p[1] = if (p[1] == "w") "b" else "w"; p[3] = "-"
        return p.joinToString(" ")
    }

    /** Ideas = the engine's principal variation after the best move. Threat = what the opponent would do if you passed. */
    suspend fun compute(sf: Stockfish, fen: String): Insight {
        val base = sf.evaluate(fen, 14)
        val arrows = mutableListOf<Arrow>()
        base.pv.getOrNull(1)?.takeIf { it.length >= 4 }?.let { arrows += arrowOf(it, BLUE) }
        base.pv.getOrNull(2)?.takeIf { it.length >= 4 }?.let { arrows += arrowOf(it, LIGHT_GREEN) }
        var note = "Blue: the opponent's best reply. Light green: your follow-up."
        val inCheck = Board().also { it.loadFromFen(fen) }.isKingAttacked()
        if (!inCheck) {
            val t = sf.evaluate(flip(fen), 14)
            val gain = t.cp + base.cp // opponent's eval after passing minus their current eval (-base.cp)
            if (gain >= 100 && t.best.length >= 4 && t.best != "(none)") {
                arrows += arrowOf(t.best, ORANGE)
                note = "Orange: the threat. If you passed, the opponent would play this. $note"
            }
        }
        return Insight(arrows, note)
    }
}
