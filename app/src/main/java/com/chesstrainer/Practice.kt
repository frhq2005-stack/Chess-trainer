package com.chesstrainer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.github.bhlangonijr.chesslib.Board
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Drill(val category: String, val title: String, val fen: String)

/** Seed set. Any valid FEN works: Stockfish grades the answer, so there is no hand-written solution to get wrong. */
val drills = listOf(
    Drill("Endgame", "Lucena position", "1K1k4/1P6/8/8/8/8/r7/2R5 w - - 0 1"),
    Drill("Endgame", "King and pawn: opposition", "8/8/8/4k3/8/4K3/4P3/8 w - - 0 1"),
    Drill("Tactics", "Back rank", "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1"),
    Drill("Tactics", "Knight fork", "r3k3/8/8/3N4/8/8/8/4K3 w - - 0 1"),
)

object Grader {
    /** A move is accepted if it loses at most 30 cp versus the engine's best. */
    suspend fun grade(sf: Stockfish, fen: String, uci: String): Pair<String, String?> {
        val board = Board(); board.loadFromFen(fen)
        val mv = board.legalMoves().firstOrNull { it.toString().startsWith(uci) } ?: return "Illegal move." to null
        val before = sf.evaluate(fen, 14)
        board.doMove(mv)
        val after = sf.evaluate(board.fen, 14)
        val loss = (before.cp + after.cp).coerceAtLeast(0)
        return if (loss <= 30) ("Correct. Loss $loss cp." to null) else ("Not best: lost $loss cp. Engine move: ${before.best}." to before.best)
    }
}

@Composable fun PracticeScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var cat by remember { mutableStateOf<String?>(null) }
    var n by remember { mutableIntStateOf(0) }
    var from by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf("") }
    var bestMove by remember { mutableStateOf<String?>(null) }
    var sf by remember { mutableStateOf<Stockfish?>(null) }
    DisposableEffect(Unit) { onDispose { sf?.close() } }
    val pool = drills.filter { cat == null || it.category == cat }
    val d = pool[n % pool.size]
    Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(null, "Endgame", "Tactics").forEach { c ->
                FilterChip(cat == c, { cat = c; n = 0; msg = ""; from = null; bestMove = null }, label = { Text(c ?: "all") }) } }
        Text(d.title)
        val black = d.fen.split(' ')[1] == "b"
        BoardView(d.fen, black, from?.let { mapOf(it to Color(0xFFFFEB3B)) } ?: emptyMap(),
            bestMove?.takeIf { it.length >= 4 && it != "(none)" }?.let { listOf(arrowOf(it, Color(0xFF81C784))) } ?: emptyList()) { sq ->
            val f = from
            if (f == null) from = sq else {
                from = null
                scope.launch {
                    msg = "Checking..."
                    val res = runCatching {
                        val e = sf ?: withContext(Dispatchers.IO) { Stockfish(ctx) }.also { sf = it }
                        Grader.grade(e, d.fen, f + sq)
                    }.getOrElse { "Error: ${it.message}" to null }
                    msg = res.first; bestMove = res.second
                }
            }
        }
        Text(msg)
        Button({ n++; msg = ""; from = null; bestMove = null }) { Text("Next") }
    }
}
