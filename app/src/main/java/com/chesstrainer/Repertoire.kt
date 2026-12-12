package com.chesstrainer
import android.content.Context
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
import com.github.bhlangonijr.chesslib.move.MoveList
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Line(val name: String, val color: String, val san: String, val uci: List<String>, val box: Int = 0, val due: Long = 0L)

object Repertoire {
    private val DAYS = longArrayOf(0, 1, 3, 7, 21, 60)
    // Low-theory, sound systems chosen so one short line covers a lot of games. Edit or add your own in the app.
    private val seeds = listOf(
        listOf("Italian Game (White)", "w", "e4 e5 Nf3 Nc6 Bc4 Bc5 c3 Nf6 d4 exd4 cxd4 Bb4+"),
        listOf("London System vs 1...d5 (White)", "w", "d4 d5 Bf4 Nf6 e3 e6 Nf3 c5 c3 Nc6"),
        listOf("Caro-Kann Advance-free main line (Black)", "b", "e4 c6 d4 d5 Nc3 dxe4 Nxe4 Bf5 Ng3 Bg6 h4 h6 Nf3 Nd7 h5 Bh7 Bd3 Bxd3 Qxd3 e6"),
        listOf("Queen's Gambit Declined (Black)", "b", "d4 d5 c4 e6 Nc3 Nf6 Bg5 Be7 e3 O-O Nf3 h6 Bh4 b6"),
    )
    private fun f(c: Context) = File(c.filesDir, "repertoire.json")

    /** Parses SAN with chesslib; returns null if any move is illegal, so bad lines never reach the trainer. */
    fun toUci(san: String): List<String>? = runCatching {
        val clean = san.replace(Regex("""\d+\.+"""), " ").trim().replace(Regex("\\s+"), " ")
        val ml = MoveList(); ml.loadFromSan(clean); ml.map { it.toString() }
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun make(name: String, color: String, san: String, box: Int = 0, due: Long = 0L): Line? =
        toUci(san)?.let { Line(name, color, san.trim(), it, box, due) }

    fun load(c: Context): List<Line> = runCatching {
        val a = JSONArray(f(c).readText())
        (0 until a.length()).mapNotNull { val o = a.getJSONObject(it)
            make(o.getString("name"), o.getString("color"), o.getString("san"), o.getInt("box"), o.getLong("due")) }
    }.getOrNull()?.takeIf { it.isNotEmpty() } ?: seeds.mapNotNull { make(it[0], it[1], it[2]) }

    fun save(c: Context, ls: List<Line>) {
        val a = JSONArray()
        ls.forEach { a.put(JSONObject().put("name", it.name).put("color", it.color).put("san", it.san)
            .put("box", it.box).put("due", it.due)) }
        f(c).writeText(a.toString())
    }

    /** Leitner boxes: a clean run moves up a box (longer gap), any miss resets to 0. */
    fun after(l: Line, perfect: Boolean): Line {
        val b = if (perfect) (l.box + 1).coerceAtMost(5) else 0
        return l.copy(box = b, due = System.currentTimeMillis() + DAYS[b] * 86_400_000L)
    }

    fun fenAt(uci: List<String>, ply: Int): String {
        val b = Board()
        for (k in 0 until ply) { val u = uci[k]; b.doMove(b.legalMoves().first { it.toString() == u }) }
        return b.fen
    }
}

@Composable fun RepertoireScreen() {
    val ctx = LocalContext.current
    val lines = remember { mutableStateListOf<Line>().also { it.addAll(Repertoire.load(ctx)) } }
    if (lines.isEmpty()) { Text("No valid lines.", Modifier.padding(16.dp)); return }
    var ci by remember { mutableIntStateOf(lines.indices.minByOrNull { lines[it].due } ?: 0) }
    val l = lines[ci]
    var ply by remember(ci) { mutableIntStateOf(if (l.color == "b") 1 else 0) }
    var missed by remember(ci) { mutableStateOf(false) }
    var msg by remember(ci) { mutableStateOf("") }
    var hint by remember(ci, ply) { mutableStateOf(false) }
    var from by remember { mutableStateOf<String?>(null) }
    val done = ply >= l.uci.size
    val fen = remember(ci, ply) { Repertoire.fenAt(l.uci, ply) }
    val marks = buildMap<String, Color> {
        if (hint && !done) { put(l.uci[ply].take(2), Color(0xFF81C784)); put(l.uci[ply].substring(2, 4), Color(0xFF81C784)) }
        from?.let { put(it, Color(0xFFFFEB3B)) }
    }
    var nm by remember { mutableStateOf("") }; var san by remember { mutableStateOf("") }
    var col by remember { mutableStateOf("w") }; var err by remember { mutableStateOf("") }
    Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(l.name); Text("Level ${l.box}/5, move ${ply / 2 + 1} of ${(l.uci.size + 1) / 2}")
        BoardView(fen, l.color == "b", marks, if (hint && !done) listOf(arrowOf(l.uci[ply], Color(0xFF81C784))) else emptyList()) { sq ->
            val f0 = from
            if (done) { from = null } else if (f0 == null) { from = sq } else {
                from = null
                if (f0 + sq == l.uci[ply].take(2) + l.uci[ply].substring(2, 4)) {
                    var p = ply + 1; if (p < l.uci.size) p++
                    ply = p
                    if (p >= l.uci.size) {
                        lines[ci] = Repertoire.after(l, !missed); Repertoire.save(ctx, lines)
                        msg = if (!missed) "Line complete. It moves up a level." else "Line complete with misses. It will come back soon."
                    }
                } else { missed = true; msg = "Not the book move." }
            }
        }
        Text(msg)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ hint = true; missed = true }) { Text("Hint") }
            Button({ ci = lines.indices.filter { it != ci }.minByOrNull { lines[it].due } ?: ci; from = null }) { Text("Next line") }
        }
        HorizontalDivider()
        Text("Add your own line (SAN, from the starting position)")
        OutlinedTextField(nm, { nm = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(san, { san = it }, label = { Text("e4 e5 Nf3 Nc6 Bb5") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(col == "w", { col = "w" }, label = { Text("I play White") })
            FilterChip(col == "b", { col = "b" }, label = { Text("I play Black") })
        }
        Button({
            val nl = Repertoire.make(nm.ifBlank { "Custom line" }, col, san)
            if (nl == null) err = "Could not parse that line. Check for an illegal move." else {
                lines.add(nl); Repertoire.save(ctx, lines); err = "Added."; nm = ""; san = ""
            }
        }) { Text("Add line") }
        Text(err)
    }
}
