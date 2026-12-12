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

/** Direct attackers only (no x-rays, no pins). Pure functions on a FEN grid, so the answers need no engine. */
object Control {
    private val knight = listOf(1 to 2, 2 to 1, -1 to 2, -2 to 1, 1 to -2, 2 to -1, -1 to -2, -2 to -1)
    private val dirs = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, 1 to -1, -1 to 1, -1 to -1)

    /** grid[rank 0..7][file 0..7], rank 0 = the 1st rank. */
    fun parse(fen: String): Array<CharArray> {
        val g = Array(8) { CharArray(8) { ' ' } }
        fen.substringBefore(' ').split('/').forEachIndexed { i, row ->
            var f = 0
            for (ch in row) if (ch.isDigit()) f += ch.digitToInt() else { g[7 - i][f] = ch; f++ }
        }
        return g
    }

    fun attackers(g: Array<CharArray>, r: Int, f: Int, white: Boolean): Int {
        var n = 0
        fun at(rr: Int, ff: Int): Char = if (rr in 0..7 && ff in 0..7) g[rr][ff] else ' '
        fun mine(c: Char, t: Char) = c.lowercaseChar() == t && c.isUpperCase() == white
        val pr = if (white) r - 1 else r + 1
        for (df in intArrayOf(-1, 1)) if (mine(at(pr, f + df), 'p')) n++
        for ((dr, df) in knight) if (mine(at(r + dr, f + df), 'n')) n++
        for (dr in -1..1) for (df in -1..1) if ((dr != 0 || df != 0) && mine(at(r + dr, f + df), 'k')) n++
        for ((dr, df) in dirs) {
            var rr = r + dr; var ff = f + df
            while (rr in 0..7 && ff in 0..7) {
                val c = g[rr][ff]
                if (c != ' ') { if (mine(c, 'q') || mine(c, if (dr != 0 && df != 0) 'b' else 'r')) n++; break }
                rr += dr; ff += df
            }
        }
        return n
    }

    fun name(r: Int, f: Int) = "${'a' + f}${r + 1}"

    /** Non-king pieces that are attacked by the enemy and have no defender. */
    fun loose(g: Array<CharArray>): Set<String> {
        val out = mutableSetOf<String>()
        for (r in 0..7) for (f in 0..7) {
            val c = g[r][f]
            if (c == ' ' || c.lowercaseChar() == 'k') continue
            val w = c.isUpperCase()
            if (attackers(g, r, f, !w) > 0 && attackers(g, r, f, w) == 0) out += name(r, f)
        }
        return out
    }
}

private val SEEDS = listOf("4k3/8/8/3q4/8/2N5/8/4K3 w - - 0 1", "r3k3/8/8/8/8/8/R7/4K3 w - - 0 1",
    "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1")

@Composable fun ControlScreen() {
    val ctx = LocalContext.current
    val fens = remember { (Store.load(ctx).map { it.fen }.distinct() + SEEDS).shuffled() }
    var mode by remember { mutableIntStateOf(0) }
    var idx by remember { mutableIntStateOf(0) }
    var sel by remember(idx, mode) { mutableStateOf(setOf<String>()) }
    var msg by remember(idx, mode) { mutableStateOf("") }
    var marks by remember(idx, mode) { mutableStateOf(mapOf<String, Color>()) }
    val fen = fens[idx % fens.size]
    val g = Control.parse(fen)
    val target = listOf("d4", "e4", "d5", "e5")[idx % 4]
    val shown = if (mode == 1) mapOf(target to Color(0xFF64B5F6))
        else if (marks.isNotEmpty()) marks else sel.associateWith { Color(0xFFFFEB3B) }
    Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(mode == 0, { mode = 0 }, label = { Text("Loose pieces") })
            FilterChip(mode == 1, { mode = 1 }, label = { Text("Square control") })
        }
        Text(if (mode == 0) "Tap every piece that is attacked and has no defender, then Check."
            else "Who controls the blue square? Counts direct attackers only.")
        BoardView(fen, false, shown) { sq -> if (mode == 0 && marks.isEmpty()) sel = if (sq in sel) sel - sq else sel + sq }
        Text(msg)
        if (mode == 0) Button({
            val truth = Control.loose(g)
            val ok = sel intersect truth; val missed = truth - sel; val wrong = sel - truth
            marks = ok.associateWith { Color(0xFF81C784) } + missed.associateWith { Color(0xFFFFB74D) } + wrong.associateWith { Color(0xFFE57373) }
            msg = if (truth.isEmpty() && sel.isEmpty()) "Correct: nothing is loose."
                else "Found ${ok.size} of ${truth.size}, ${wrong.size} wrong. Green: right, orange: missed, red: wrong."
        }) { Text("Check") }
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val r = target[1].digitToInt() - 1; val f = target[0] - 'a'
            val aw = Control.attackers(g, r, f, true); val ab = Control.attackers(g, r, f, false)
            listOf("White" to 1, "Equal" to 0, "Black" to -1).forEach { (label, v) ->
                OutlinedButton({ msg = (if ((aw - ab).coerceIn(-1, 1) == v) "Correct. " else "Not quite. ") + "White attackers: $aw, Black: $ab." }) { Text(label) } }
        }
        Button({ idx++ }) { Text("Next") }
    }
}
