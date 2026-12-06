package com.pulse.card.agent

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * A small Linux (Alpine) inside Tommy's private storage, run with proot: no root, nothing outside the app.
 * Android only lets an app execute files from its native library directory, so proot and its loader ship there
 * (libproot.so, libproot_loader.so); programs inside the sandbox are mapped by that loader instead of being executed directly.
 *
 *   files/agent/rootfs      the Linux system (Alpine + Node + Claude Code)
 *   files/agent/workspace   the agent's own folder, seen inside as /root/tommy (kept when the system is reinstalled)
 */
object Sandbox {
    enum class Stage { MISSING, INSTALLING, READY, FAILED }
    data class State(val stage: Stage = Stage.MISSING, val log: List<String> = emptyList(), val version: String = "")

    val state = MutableStateFlow(State())
    private val lock = Mutex()
    const val WORK = "/root/tommy"

    fun base(c: Context) = File(c.filesDir, "agent")
    fun rootfs(c: Context) = File(base(c), "rootfs")
    fun workspace(c: Context) = File(base(c), "workspace")
    private fun marker(c: Context) = File(base(c), "installed")

    fun refresh(c: Context) {
        if (state.value.stage == Stage.INSTALLING) return
        val m = marker(c)
        state.value = if (m.exists()) State(Stage.READY, version = m.readText().trim()) else State(Stage.MISSING)
    }

    private fun say(line: String) {
        android.util.Log.i("TommyAgent", line)
        state.value = state.value.let { it.copy(log = (it.log + line).takeLast(60)) }
    }

    data class Result(val code: Int, val out: String)

    /** Run a command inside the sandbox. [env] is added to a clean environment; [onLine] sees each output line as it arrives. */
    fun exec(c: Context, cmd: List<String>, env: Map<String, String> = emptyMap(), cwd: String = "/root", timeoutSec: Long = 600, onLine: ((String) -> Unit)? = null): Result {
        val libs = File(c.applicationInfo.nativeLibraryDir)
        val b = base(c); val tmp = File(b, "tmp").apply { mkdirs() }; val lib = File(b, "lib").apply { mkdirs() }
        workspace(c).mkdirs()
        // proot asks for "libtalloc.so.2"; an APK can only carry names ending in .so, so link it under the name it wants.
        val talloc = File(lib, "libtalloc.so.2")
        // The native library directory moves on every app update, so re-point the link whenever it is stale.
        val want = File(libs, "libtalloc.so").path
        if (runCatching { android.system.Os.readlink(talloc.path) }.getOrNull() != want) { talloc.delete(); runCatching { android.system.Os.symlink(want, talloc.path) } }

        val args = listOf(File(libs, "libproot.so").path, "--kill-on-exit", "-0", "--link2symlink", "-r", rootfs(c).path,
            "-b", "/dev", "-b", "/proc", "-b", "/sys", "-b", "${workspace(c).path}:$WORK", "-w", cwd,
            // Drop the Android-side library path before the Linux program starts.
            "/bin/sh", "-c", "unset LD_LIBRARY_PATH PROOT_LOADER PROOT_TMP_DIR; exec \"\$@\"", "sh") + cmd
        val pb = ProcessBuilder(args).redirectErrorStream(true)
        pb.environment().apply {
            clear()
            put("LD_LIBRARY_PATH", "${lib.path}:${libs.path}")
            put("PROOT_LOADER", File(libs, "libproot_loader.so").path)
            put("PROOT_TMP_DIR", tmp.path)
            put("HOME", "/root"); put("USER", "root"); put("TERM", "dumb"); put("LANG", "C.UTF-8"); put("TMPDIR", "/tmp")
            put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin")
            putAll(env)
        }
        val p = pb.start()
        p.outputStream.close()
        val out = StringBuilder()
        val reader = Thread { runCatching { p.inputStream.bufferedReader().forEachLine { l -> synchronized(out) { if (out.length < 400_000) out.append(l).append('\n') }; onLine?.invoke(l) } } }.apply { start() }
        val done = p.waitFor(timeoutSec, TimeUnit.SECONDS)
        if (!done) { p.destroyForcibly(); p.waitFor(5, TimeUnit.SECONDS) }
        reader.join(3000)
        return Result(if (done) p.exitValue() else -1, synchronized(out) { out.toString() } + if (done) "" else "\n[timed out after ${timeoutSec}s]")
    }

    /** Unpack Alpine, then install Node and Claude Code inside it (about 400 MB, a few minutes on Wi-Fi). */
    suspend fun install(c: Context): Boolean = lock.withLock { withContext(Dispatchers.IO) {
        val ctx = c.applicationContext
        state.value = State(Stage.INSTALLING)
        runCatching {
            val root = rootfs(ctx)
            marker(ctx).delete()
            if (root.exists()) { say("Removing the old system…"); wipe(root) }
            root.mkdirs()
            say("Unpacking Alpine Linux…")
            val tar = ProcessBuilder("/system/bin/tar", "-xz", "-C", root.path).redirectErrorStream(true).start()
            val drain = Thread { runCatching { tar.inputStream.bufferedReader().forEachLine { } } }.apply { start() }
            ctx.assets.open("agent/alpine-rootfs.bin").use { i -> tar.outputStream.use { o -> i.copyTo(o) } }
            tar.waitFor(); drain.join(2000)
            check(File(root, "bin/busybox").exists()) { "Could not unpack the Linux system." }
            File(root, "etc/resolv.conf").writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
            File(root, "tmp").mkdirs()

            say("Starting Linux…")
            val hello = exec(ctx, listOf("cat", "/etc/alpine-release"), timeoutSec = 60)
            check(hello.code == 0) { "Linux did not start: ${hello.out.trim().takeLast(300)}" }
            say("Alpine ${hello.out.trim()} is running.")

            say("Installing Node.js…")
            val apk = exec(ctx, listOf("apk", "add", "--no-cache", "nodejs", "npm", "libgcc", "libstdc++", "ripgrep", "ca-certificates"), timeoutSec = 900) { l -> if (l.startsWith("(") || l.startsWith("OK")) say(l.take(90)) }
            check(apk.code == 0) { "Package install failed: ${apk.out.trim().takeLast(300)}" }

            say("Installing Claude Code (about 350 MB)…")
            val npm = exec(ctx, listOf("npm", "install", "-g", "--no-audit", "--no-fund", "@anthropic-ai/claude-code"), timeoutSec = 1800) { l -> if (l.isNotBlank()) say(l.take(90)) }
            check(npm.code == 0) { "Claude Code install failed: ${npm.out.trim().takeLast(300)}" }

            val v = exec(ctx, listOf("claude", "--version"), env = mapOf("USE_BUILTIN_RIPGREP" to "0"), timeoutSec = 120)
            check(v.code == 0) { "Claude Code did not start: ${v.out.trim().takeLast(300)}" }
            val version = v.out.trim().lines().last()
            marker(ctx).writeText(version)
            say("Ready: $version")
            state.value = state.value.copy(stage = Stage.READY, version = version)
            true
        }.getOrElse { e ->
            say("Failed: ${e.message}")
            state.value = state.value.copy(stage = Stage.FAILED)
            false
        }
    } }

    /** Remove the Linux system (the agent's workspace stays). */
    suspend fun uninstall(c: Context) = lock.withLock { withContext(Dispatchers.IO) {
        marker(c).delete(); wipe(rootfs(c)); wipe(File(base(c), "tmp")); state.value = State(Stage.MISSING)
    } }

    /** Delete a tree without following symlinks (the Linux system is full of them, some pointing outside it). */
    private fun wipe(f: File) {
        ProcessBuilder("/system/bin/chmod", "-R", "u+rwx", f.path).redirectErrorStream(true).start().apply { inputStream.readBytes(); waitFor() }
        ProcessBuilder("/system/bin/rm", "-rf", f.path).redirectErrorStream(true).start().apply { inputStream.readBytes(); waitFor() }
    }

    fun sizeMb(c: Context): Long = runCatching {
        val p = ProcessBuilder("/system/bin/du", "-sm", base(c).path).redirectErrorStream(true).start()
        p.inputStream.bufferedReader().readText().trim().lines().last().substringBefore('\t').trim().toLong()
    }.getOrDefault(0)
}
