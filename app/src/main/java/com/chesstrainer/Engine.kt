package com.chesstrainer
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Stockfish run as a child process over UCI. Binary must ship as jniLibs/arm64-v8a/libstockfish.so */
class Stockfish(context: Context) : AutoCloseable {
    data class Eval(val cp: Int, val best: String, val pv: List<String> = emptyList())
    private val proc = ProcessBuilder(File(context.applicationInfo.nativeLibraryDir, "libstockfish.so").path)
        .redirectErrorStream(true).start()
    private val out = proc.outputStream.bufferedWriter()
    private val inp = proc.inputStream.bufferedReader()
    private val lock = Mutex()
    private val score = Regex("score (cp|mate) (-?\\d+)")

    init {
        send("uci"); await("uciok")
        send("setoption name Threads value 2"); send("setoption name Hash value 64")
        send("isready"); await("readyok")
    }
    private fun send(s: String) { out.write(s + "\n"); out.flush() }
    private fun await(prefix: String) {
        while (true) { val l = inp.readLine() ?: error("engine died"); if (l.startsWith(prefix)) return }
    }

    /** Score is from the side to move's perspective, clamped to +-1000 cp. */
    suspend fun evaluate(fen: String, depth: Int = 12): Eval = lock.withLock {
        withContext(Dispatchers.IO) {
            send("position fen $fen"); send("go depth $depth")
            var cp = 0; var pv = emptyList<String>()
            while (true) {
                val l = inp.readLine() ?: error("engine died")
                if (l.startsWith("info") && " score " in l && "bound" !in l) score.find(l)?.let { m ->
                    val v = m.groupValues[2].toInt()
                    if (" pv " in l) pv = l.substringAfter(" pv ").trim().split(" ").filter { it.isNotEmpty() }
                    cp = if (m.groupValues[1] == "mate") (if (v > 0) 1000 else -1000) else v.coerceIn(-1000, 1000)
                }
                if (l.startsWith("bestmove")) return@withContext Eval(cp, l.split(" ").getOrElse(1) { "(none)" }, pv)
            }
            @Suppress("UNREACHABLE_CODE") Eval(0, "")
        }
    }
    override fun close() { runCatching { send("quit") }; proc.destroy() }
}

/** Seam for Maia. Implement with ONNX Runtime + a Maia ONNX export; returns move -> probability for a rating band. */
interface HumanModel { suspend fun movePolicy(fen: String, ratingBand: Int): Map<String, Float> }
