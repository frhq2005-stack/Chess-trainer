package com.chesstrainer
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.horizontalScroll

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF81B64C))) {
            Surface(Modifier.fillMaxSize()) { App() } } }
    }
}

@Composable fun App() {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var mistakes by remember { mutableStateOf(listOf<Mistake>()) }
    var phase by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { mistakes = Store.load(ctx) }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        ScrollableTabRow(tab, edgePadding = 0.dp) { listOf("Analyze", "Review", "Practice", "Openings", "Control", "Coords", "Settings").forEachIndexed { i, t ->
            Tab(tab == i, { tab = i }, text = { Text(t) }) } }
        when (tab) {
            0 -> AnalyzeScreen { mistakes = it; Store.save(ctx, it) }
            1 -> Column {
                Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null, "opening", "middlegame", "endgame").forEach { p ->
                        FilterChip(phase == p, { phase = p }, label = { Text(p ?: "all") }) } }
                key(phase) { ReviewScreen(mistakes.filter { phase == null || it.phase == phase }) }
            }
            2 -> PracticeScreen()
            3 -> RepertoireScreen()
            4 -> ControlScreen()
            5 -> CoordinateDrill()
            else -> SettingsScreen()
        }
    }
}

@Composable fun AnalyzeScreen(onMistakes: (List<Mistake>) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf(listOf<String>()) }
    var leaks by remember { mutableStateOf(listOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(user, { user = it }, label = { Text("chess.com username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(enabled = !busy && user.isNotBlank(), onClick = {
            busy = true
            scope.launch {
                runCatching {
                    status = "Fetching games..."
                    val games = ChessCom().recentGames(user.trim()).take(10)
                    val profile = Profile(); val all = mutableListOf<Mistake>()
                    Stockfish(ctx).use { sf ->
                        games.forEachIndexed { i, g -> status = "Analyzing game ${i + 1}/${games.size}"
                            all += Analyzer.analyze(sf, g, user.trim(), ctx.cacheDir, 10, profile) }
                    }
                    plan = Analyzer.plan(profile)
                    status = "Scanning openings..."
                    val saved = Repertoire.load(ctx)
                    val rep = Stockfish(ctx).use { OpeningScan.scan(it, games, user.trim(), ctx.cacheDir, saved) }
                    Repertoire.save(ctx, saved.map { if (it.name in rep.leaky) it.copy(box = 0, due = 0L) else it })
                    leaks = rep.text
                    onMistakes(all.sortedByDescending { it.loss }.take(30))
                    status = "Done: ${games.size} games, ${all.size} mistakes. Open Review to train on them."
                }.onFailure { status = "Error: ${it.message}" }
                busy = false
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Analyze my games") }
        Text(status)
        plan.forEachIndexed { i, s -> Card(Modifier.fillMaxWidth()) { Text("${i + 1}. $s", Modifier.padding(14.dp)) } }
        if (leaks.isNotEmpty()) Text("Opening leaks (lines with real mistakes are reset in Openings)")
        leaks.forEach { Card(Modifier.fillMaxWidth()) { Text(it, Modifier.padding(14.dp)) } }
    }
}

@Composable fun ReviewScreen(ms: List<Mistake>) {
    if (ms.isEmpty()) { Text("Analyze your games first.", Modifier.padding(16.dp)); return }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var i by remember { mutableIntStateOf(0) }
    var from by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf(false) }
    var explanation by remember { mutableStateOf("") }
    var insight by remember { mutableStateOf<Insight?>(null) }
    var sf by remember { mutableStateOf<Stockfish?>(null) }
    DisposableEffect(Unit) { onDispose { sf?.close() } }
    val m = ms[i % ms.size]
    val marks = buildMap<String, Color> {
        if (revealed) {
            put(m.played.take(2), Color(0xFFE57373)); put(m.played.substring(2, 4), Color(0xFFE57373))
            put(m.best.take(2), Color(0xFF81C784)); put(m.best.substring(2, 4), Color(0xFF81C784))
        }
        from?.let { put(it, Color(0xFFFFEB3B)) }
    }
    val arrows = buildList<Arrow> {
        if (revealed) { add(arrowOf(m.played, Color(0xFFE57373))); add(arrowOf(m.best, Color(0xFF81C784))) }
        insight?.let { addAll(it.arrows) }
    }
    Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Mistake ${i % ms.size + 1}/${ms.size}  (${m.phase}, -${m.loss} cp)")
        Text(if (m.fen.split(' ')[1] == "w") "White to move: find the best move" else "Black to move: find the best move")
        BoardView(m.fen, flipped = m.fen.split(' ')[1] == "b", marks = marks, arrows = arrows) { sq ->
            val f = from
            if (f == null) from = sq else {
                if (f + sq == m.best.take(4)) { feedback = "Correct."; revealed = true } else feedback = "Not the best move. Try again."
                from = null
            }
        }
        Text(feedback)
        if (revealed) Text("Red: your move in the game (${m.played}). Green: best (${m.best}).")
        insight?.let { Text(it.note) }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ revealed = true }) { Text("Reveal") }
            OutlinedButton({ scope.launch {
                revealed = true; feedback = "Analyzing..."
                runCatching {
                    val e = sf ?: withContext(Dispatchers.IO) { Stockfish(ctx) }.also { sf = it }
                    insight = Insights.compute(e, m.fen); feedback = ""
                }.onFailure { feedback = "Error: ${it.message}" }
            } }) { Text("Ideas") }
            OutlinedButton({ scope.launch {
                explanation = "Thinking..."
                explanation = runCatching { Explainer(apiKey = { Keys.get(ctx) }).explain(m.fen, m.played, m.best, m.loss) }
                    .getOrElse { "Error: ${it.message}" }
            } }) { Text("Explain") }
            Button({ i++; from = null; feedback = ""; revealed = false; explanation = ""; insight = null }) { Text("Next") }
        }
        if (explanation.isNotEmpty()) Card(Modifier.fillMaxWidth()) { Text(explanation, Modifier.padding(14.dp)) }
    }
}

@Composable fun SettingsScreen() {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(key, { key = it; saved = false }, label = { Text("Anthropic API key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Button({ Keys.set(ctx, key); saved = true }) { Text("Save (encrypted on device)") }
        if (saved) Text("Saved.")
    }
}

@Composable fun CoordinateDrill() {
    var target by remember { mutableStateOf(randomSquare()) }
    var score by remember { mutableIntStateOf(0) }; var tries by remember { mutableIntStateOf(0) }
    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Find: $target", fontSize = 32.sp); Text("$score / $tries")
        Spacer(Modifier.height(16.dp))
        for (rank in 7 downTo 0) Row(Modifier.fillMaxWidth()) {
            for (file in 0..7) {
                val name = "${'a' + file}${rank + 1}"
                Box(Modifier.weight(1f).aspectRatio(1f)
                    .background(if ((file + rank) % 2 == 0) Color(0xFF769656) else Color(0xFFEEEED2))
                    .clickable { tries++; if (name == target) { score++; target = randomSquare() } })
            }
        }
    }
}
private fun randomSquare() = "${('a'..'h').random()}${(1..8).random()}"
