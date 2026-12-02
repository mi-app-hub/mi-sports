package com.jlees.misports

import com.jlees.misports.sports.Saved
import com.jlees.misports.sports.md5
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.GZIPOutputStream

class SavedTest {
    // nothing listens on port 1: the fetch fails at once, as offline
    private val url = "http://127.0.0.1:1/teams/13/schedule"

    @Test fun aFailedFetchGivesTheLastAnswerKept() {
        val dir = Files.createTempDirectory("answers").toFile()
        Saved.dir = dir
        GZIPOutputStream(File(dir, md5(url)).outputStream()).use { it.write("""{"kept":true}""".toByteArray()) }
        assertEquals("""{"kept":true}""", Saved.get(url))
    }

    @Test fun withNothingKeptTheFailureIsPassedOn() {
        Saved.dir = Files.createTempDirectory("answers").toFile()
        try { Saved.get(url); fail("expected the failure") } catch (_: IOException) {}
    }

    @Test fun anAnswerKeptLatelyIsntRewrittenWithinItsGap() {
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex -> val b = "new".toByteArray(); ex.sendResponseHeaders(200, b.size.toLong()); ex.responseBody.use { it.write(b) } }
        server.start()
        try {
            val live = "http://127.0.0.1:${server.address.port}/summary"
            val dir = Files.createTempDirectory("answers").toFile()
            Saved.dir = dir
            val kept = File(dir, md5(live))
            GZIPOutputStream(kept.outputStream()).use { it.write("old".toByteArray()) } // kept just now
            assertEquals("new", Saved.get(live, keepEveryMs = 60_000))
            assertEquals("old", java.util.zip.GZIPInputStream(kept.inputStream()).use { it.readBytes().decodeToString() })
            // with no gap asked for, it's kept each time
            Saved.get(live)
            assertEquals("new", java.util.zip.GZIPInputStream(kept.inputStream()).use { it.readBytes().decodeToString() })
        } finally { server.stop(0) }
    }

    @Test fun aFreshKeptAnswerIsUsedWithoutAsking() {
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex -> val b = "new".toByteArray(); ex.sendResponseHeaders(200, b.size.toLong()); ex.responseBody.use { it.write(b) } }
        server.start()
        try {
            val teams = "http://127.0.0.1:${server.address.port}/teams"
            val dir = Files.createTempDirectory("answers").toFile()
            Saved.dir = dir
            val kept = File(dir, md5(teams))
            GZIPOutputStream(kept.outputStream()).use { it.write("old".toByteArray()) }
            assertEquals("old", Saved.get(teams, freshForMs = 86_400_000)) // kept just now: not asked
            kept.setLastModified(System.currentTimeMillis() - 2 * 86_400_000L)
            assertEquals("new", Saved.get(teams, freshForMs = 86_400_000)) // a day old: asked again
        } finally { server.stop(0) }
    }
}
