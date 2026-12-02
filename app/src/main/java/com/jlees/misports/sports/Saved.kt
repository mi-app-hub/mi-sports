// The last good answer of each page's request (a team's schedule, roster, stats and news; a player's pages; a game's
// summary; standings), kept on disk, so a page, the widgets and the timeline's team seasons show what was loaded last
// when the network or ESPN fails, rather than an error or a blank. Gzipped (JSON shrinks about tenfold); the least
// recently written go first past 10 MB. Live scoreboards never fall back to this: they're saved as scoreboards
// (ScoresStore), and an old copy taken for a fresh one would show a game as it was, as if now.
package com.jlees.misports.sports

import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

object Saved {
    private const val MAX_BYTES = 10L * 1024 * 1024
    /** How long an answer about something over is read from disk without asking again: a month (it won't change). */
    const val SETTLED_MS = 30L * 24 * 3_600_000

    /** Whether what ended on [end] is settled: over two days (late results and corrections in), so its answer stays as it is. */
    fun settled(end: java.time.LocalDate, today: java.time.LocalDate = java.time.LocalDate.now()) = end.plusDays(2).isBefore(today)
    /** Where answers are kept (the cache folder's "answers"), set when the saved data is first loaded (SportsData). */
    @Volatile var dir: File? = null

    /**
     * [url]'s answer, fetched and kept (unless one was kept less than [keepEveryMs] ago: a live game's summary is asked
     * for often); when the fetch fails, the one kept, if any. "Not found" (HTTP 4xx) is an answer, passed on as it is.
     * With [freshForMs], one kept within that long is used without asking at all (lists that barely change: teams).
     */
    fun get(url: String, keepEveryMs: Long = 0, freshForMs: Long = 0): String {
        val f = dir?.let { File(it, md5(url)) }
        if (freshForMs > 0 && f != null && f.exists() && System.currentTimeMillis() - f.lastModified() < freshForMs)
            runCatching { return read(f) }
        return try {
            Http.get(url).also { body -> if (f != null && System.currentTimeMillis() - f.lastModified() >= keepEveryMs) keep(f, body) }
        } catch (e: IOException) {
            if (e is HttpStatus && e.missing) throw e
            f?.takeIf { it.exists() }?.let { runCatching { read(it) }.getOrNull() } ?: throw e
        }
    }

    private fun read(f: File) = GZIPInputStream(f.inputStream()).use { s -> s.readBytes().decodeToString() }

    private fun keep(f: File, body: String) {
        val tmp = File(f.path + ".tmp")
        runCatching {
            GZIPOutputStream(tmp.outputStream()).use { it.write(body.toByteArray()) }
            tmp.renameTo(f)
        }.onFailure { tmp.delete() }
    }

    /** Keeps the folder within 10 MB, the least recently written going first (at launch, off the main thread). */
    fun trim() {
        val files = dir?.listFiles() ?: return
        overBudget(files.map { it.lastModified() to it.diskBytes() }, MAX_BYTES).forEach { files[it].delete() }
    }
}
