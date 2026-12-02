package com.jlees.misports

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pages' fetches are cached by their key alone (rememberLoad): two fetches of different things under one key hand each
 * other's answer back, which crashed a team page in the release build (R8 merges look-alike lambdas, so the old
 * key-plus-class couldn't tell them apart). Every key must fetch one thing: the same key, the same code.
 */
class LoadKeysTest {
    @Test fun eachLoadKeyFetchesOneThing() {
        // the fetch is the block after the call's arguments (which may hold a block of their own: every = { … })
        val call = Regex("""rememberLoad\("([^"]+)"[^\n]*?\)\s*\{\s*([^\n]*)""")
        val byKey = File("src/main/java").walk().filter { it.extension == "kt" }
            .flatMap { f -> call.findAll(f.readText()).map { it.groupValues[1] to it.groupValues[2].trim() } }
            .groupBy({ it.first }, { it.second })
        assertTrue("no rememberLoad calls found: the test is looking in the wrong place", byKey.isNotEmpty())
        val clashes = byKey.filterValues { it.toSet().size > 1 }
        assertTrue("keys that fetch different things: $clashes", clashes.isEmpty())
    }
}
