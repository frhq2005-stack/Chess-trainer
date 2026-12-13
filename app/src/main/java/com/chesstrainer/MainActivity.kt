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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    var coach by remember { mutableStateOf<CoachExplanation?>(null) }
    var coachFacts by remember { mutableStateOf<CoachFacts?>(null) }
    var coachBusy by remember { mutableStateOf(false) }
    var coachError by remember { mutableStateOf("") }
    var coachJob by remember { mutableStateOf<Job?>(null) }
    var insight by remember { mutableStateOf<Insight?>(null) }
    var sf by remember { mutableStateOf<Stockfish?>(null) }
    val coachReady = remember { Keys.load(ctx).ready }
    DisposableEffect(Unit) { onDispose { coachJob?.cancel(); sf?.close() } }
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
            } }) { Text("Engine lines") }
            OutlinedButton(enabled = !coachBusy && coachReady, onClick = {
                coachJob = scope.launch {
                    coachBusy = true; coach = null; coachFacts = null; coachError = ""
                    try {
                        val e = sf ?: withContext(Dispatchers.IO) { Stockfish(ctx) }.also { sf = it }
                        val facts = Coach.facts(e, m)
                        coachFacts = facts
                        val cfg = Keys.load(ctx)
                        if (!cfg.ready) error("Add an API key in Settings first.")
                        coach = CoachResponse.parse(LlmClient(cfg).complete(Coach.SYSTEM, Coach.prompt(facts)))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        coachError = "Coach: ${e.message ?: e.javaClass.simpleName}"
                    } finally {
                        coachBusy = false
                    }
                }
            }) { Text(if (coachBusy) "Coaching..." else "Coach") }
            Button({
                coachJob?.cancel(); coachJob = null
                i++; from = null; feedback = ""; revealed = false
                coach = null; coachFacts = null; coachError = ""; coachBusy = false; insight = null
            }) { Text("Next") }
        }
        if (!coachReady) Text("Add an LLM API key in Settings to use Coach.", color = MaterialTheme.colorScheme.secondary)
        if (coachBusy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text("Checking the engine, then asking the coach...")
        }
        if (coachError.isNotEmpty()) Text(coachError, color = MaterialTheme.colorScheme.error)
        coach?.let { CoachCard(it) }
        coachFacts?.let { EngineNote(it) }
    }
}

@Composable fun SettingsScreen() {
    val ctx = LocalContext.current
    val initial = remember { Keys.load(ctx) }
    var provider by remember { mutableStateOf(initial.provider) }
    var key by remember { mutableStateOf(initial.apiKey) }
    var model by remember { mutableStateOf(initial.model) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var saved by remember { mutableStateOf(false) }
    val defaults = if (provider == LlmProvider.ANTHROPIC)
        "claude-sonnet-4-5" to "https://api.anthropic.com"
    else "gpt-4.1-mini" to "https://api.openai.com/v1"
    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("LLM coach", style = MaterialTheme.typography.titleMedium)
        Text("The coach explains reviewed mistakes: the idea behind the best move, what your move allowed, and the plans it ruled out.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LlmProvider.values().forEach { p ->
                FilterChip(provider == p, {
                    provider = p; key = ""; model = ""; baseUrl = ""; saved = false
                }, label = { Text(p.label) })
            }
        }
        OutlinedTextField(key, { key = it; saved = false }, label = { Text("API key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(model, { model = it; saved = false }, label = { Text("Model (optional)") },
            placeholder = { Text(defaults.first) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(baseUrl, { baseUrl = it; saved = false }, label = { Text("Base URL (optional)") },
            placeholder = { Text(defaults.second) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button({ Keys.save(ctx, LlmSettings(provider, key, model, baseUrl)); saved = true }) {
            Text("Save (encrypted on device)")
        }
        if (saved) Text(if (key.isBlank()) "Saved. Add a key before using Coach." else "Saved. The coach is ready.")
        HorizontalDivider()
        Text("Privacy", style = MaterialTheme.typography.titleMedium)
        Text("Coach sends the position, the Stockfish lines, your move and the engine's best move to the provider you choose. It does not send your games or username. The API key is stored encrypted on this device.")
        Text("OpenAI-compatible providers: use a base URL that includes the API version, for example https://openrouter.ai/api/v1.", fontSize = 12.sp)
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
