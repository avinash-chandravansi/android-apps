package com.avinash.mast

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.File
import java.io.OutputStreamWriter

enum class Link { Down, Connecting, Up, NoRoot }

/** One root helper per foreground session; atcid runs only while it lives. */
class ModemSession(private val ctx: Context) {
    val link = MutableStateFlow(Link.Down)
    private var proc: Process? = null
    private var rd: BufferedReader? = null
    private var wr: OutputStreamWriter? = null
    private val mutex = Mutex()

    private fun startLocked(): Boolean {
        link.value = Link.Connecting
        return try {
            val apk = ctx.applicationInfo.sourceDir
            val p = ProcessBuilder("su", "-c", "start atcid-daemon-u; CLASSPATH=$apk exec app_process / com.avinash.mast.MastHelper").start()
            proc = p; rd = p.inputStream.bufferedReader(); wr = OutputStreamWriter(p.outputStream)
            val hello = rd!!.readLine()
            if (hello == null || !hello.startsWith("OK")) { link.value = Link.NoRoot; stopLocked(); false } else { link.value = Link.Up; true }
        } catch (e: Exception) { link.value = Link.NoRoot; false }
    }

    private fun stopLocked() {
        try { wr?.write("QUIT\n"); wr?.flush() } catch (_: Exception) { }
        try { proc?.destroy() } catch (_: Exception) { }
        proc = null; rd = null; wr = null
        Root.sh("stop atcid-daemon-u")
        if (link.value != Link.NoRoot) link.value = Link.Down
    }

    /** Raw helper command (AT ..., ARM ..., DISARM, RADIO). Restarts the helper once if it died. */
    suspend fun send(line: String, timeoutMs: Long = 12_000): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            repeat(2) {
                if (proc == null && !startLocked()) return@withLock "ERR no root"
                val r = withTimeoutOrNull(timeoutMs) {
                    runCatching { wr!!.write(line + "\n"); wr!!.flush(); rd!!.readLine() }.getOrNull()
                }
                if (r != null) { Log.add(ctx, "> $line\n< $r"); return@withLock r }
                stopLocked()
            }
            "ERR modem link"
        }
    }
    suspend fun at(cmd: String) = send("AT $cmd")
    suspend fun close() = withContext(Dispatchers.IO) { mutex.withLock { stopLocked() } }
}

/** AT+EPBSE fields: GSM, UMTS, LTE 1-32, LTE 33-64, ... (decimal). Only the two LTE words are ever changed. */
data class Mask(val f: List<Long>) {
    val bands: Set<Int> get() = (0 until 32).filter { (f[2] shr it) and 1L == 1L }.map { it + 1 }.toSet() +
            (0 until 32).filter { (f[3] shr it) and 1L == 1L }.map { it + 33 }.toSet()
    fun with(bands: Set<Int>): Mask {
        var lo = 0L; var hi = 0L
        bands.forEach { if (it in 1..32) lo = lo or (1L shl (it - 1)) else if (it in 33..64) hi = hi or (1L shl (it - 33)) }
        return Mask(f.toMutableList().also { it[2] = lo; it[3] = hi })
    }
    override fun toString() = f.joinToString(",")
    companion object {
        fun parse(s: String?): Mask? = s?.trim()?.removePrefix("+EPBSE:")?.split(",")?.map { it.trim().toLongOrNull() ?: return null }?.takeIf { it.size >= 4 }?.let { Mask(it) }
    }
}

data class Lock(val earfcn: Int, val pci: Int)

/** Typed modem operations on top of the session. */
class ModemApi(val s: ModemSession) {
    private fun payload(r: String) = if (r.startsWith("OK ")) r.substring(3) else null
    suspend fun readMask(): Mask? = Mask.parse(payload(s.at("AT+EPBSE?"))?.substringAfter("+EPBSE:"))
    suspend fun supported(): Mask? = Mask.parse(payload(s.at("AT+EPBSE=?"))?.substringAfter("+EPBSE:"))
    suspend fun writeMask(m: Mask) = s.at("AT+EPBSE=$m").startsWith("OK")
    /** +EMMCHLCK: 0  or  +EMMCHLCK: 1,7,0,<earfcn>,<pci>[,<mode>] */
    suspend fun readLock(): Result<Lock?> {
        val p = payload(s.at("AT+EMMCHLCK?"))?.substringAfter("+EMMCHLCK:")?.split(",")?.map { it.trim() } ?: return Result.failure(Exception("no reply"))
        return Result.success(if (p.firstOrNull() == "1" && p.size >= 5) Lock(p[3].toInt(), p[4].toInt()) else null)
    }
    suspend fun lock(l: Lock) = s.at("AT+EMMCHLCK=1,7,0,${l.earfcn},${l.pci}").startsWith("OK")
    suspend fun unlock() = s.at("AT+EMMCHLCK=0").startsWith("OK")
    suspend fun radioCycle() = s.send("RADIO", 20_000)
}

object Root {
    fun sh(cmd: String, timeoutS: Long = 20): String = try {
        val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
        if (!p.waitFor(timeoutS, java.util.concurrent.TimeUnit.SECONDS)) { p.destroy(); "timeout" } else p.inputStream.bufferedReader().readText().trim()
    } catch (e: Exception) { e.toString() }
}

object Log {
    fun add(ctx: Context, s: String) = try {
        val f = File(ctx.filesDir, "modem.log"); if (f.length() > 400_000) f.writeText("")
        f.appendText("${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())} $s\n")
    } catch (_: Exception) { }
    fun tail(ctx: Context, n: Int = 120) = try { File(ctx.filesDir, "modem.log").readLines().takeLast(n).joinToString("\n") } catch (_: Exception) { "" }
}
