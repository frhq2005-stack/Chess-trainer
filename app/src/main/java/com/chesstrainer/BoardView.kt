package com.chesstrainer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.sp
import kotlin.math.hypot

data class Arrow(val from: String, val to: String, val color: Color)
fun arrowOf(uci: String, color: Color) = Arrow(uci.take(2), uci.substring(2, 4), color)

private val glyph = mapOf('k' to "\u265A", 'q' to "\u265B", 'r' to "\u265C", 'b' to "\u265D", 'n' to "\u265E", 'p' to "\u265F")

private fun DrawScope.drawArrow(a: Offset, b: Offset, color: Color, sq: Float) {
    val dx = b.x - a.x; val dy = b.y - a.y; val len = hypot(dx, dy)
    if (len < 1f) return
    val ux = dx / len; val uy = dy / len
    val head = sq * 0.4f
    val start = Offset(a.x + ux * sq * 0.2f, a.y + uy * sq * 0.2f)
    val tip = Offset(b.x - ux * sq * 0.08f, b.y - uy * sq * 0.08f)
    val base = Offset(tip.x - ux * head, tip.y - uy * head)
    drawLine(color, start, base, strokeWidth = sq * 0.16f)
    val px = -uy * head * 0.5f; val py = ux * head * 0.5f
    val path = Path().apply { moveTo(tip.x, tip.y); lineTo(base.x + px, base.y + py); lineTo(base.x - px, base.y - py); close() }
    drawPath(path, color)
}

@Composable fun BoardView(fen: String, flipped: Boolean, marks: Map<String, Color>, arrows: List<Arrow> = emptyList(), onTap: (String) -> Unit) {
    val rows = fen.substringBefore(' ').split('/').map { r ->
        buildList { r.forEach { ch -> if (ch.isDigit()) repeat(ch.digitToInt()) { add(' ') } else add(ch) } } }
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            for (r in 0..7) Row(Modifier.fillMaxWidth()) {
                for (c in 0..7) {
                    val file = if (flipped) 7 - c else c
                    val rank = if (flipped) r + 1 else 8 - r
                    val name = "${'a' + file}$rank"
                    val ch = rows[8 - rank][file]
                    val base = if ((file + rank) % 2 == 1) Color(0xFF769656) else Color(0xFFEEEED2)
                    Box(Modifier.weight(1f).aspectRatio(1f).background(marks[name] ?: base).clickable { onTap(name) },
                        contentAlignment = Alignment.Center) {
                        if (ch != ' ') Text(glyph[ch.lowercaseChar()]!! + "\uFE0E", fontSize = 30.sp,
                            color = if (ch.isUpperCase()) Color.White else Color.Black)
                    }
                }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            val sq = size.width / 8f
            fun center(n: String): Offset {
                val f = n[0] - 'a'; val r = n[1].digitToInt()
                val col = if (flipped) 7 - f else f; val row = if (flipped) r - 1 else 8 - r
                return Offset((col + 0.5f) * sq, (row + 0.5f) * sq)
            }
            arrows.forEach { drawArrow(center(it.from), center(it.to), it.color.copy(alpha = 0.85f), sq) }
        }
    }
}
