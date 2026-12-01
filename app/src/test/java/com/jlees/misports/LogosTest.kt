package com.jlees.misports

import com.jlees.misports.sports.overBudget
import com.jlees.misports.sports.sizeBucket
import org.junit.Assert.assertEquals
import org.junit.Test

class LogosTest {
    @Test fun oneCopyPerImageForNearbySizes() {
        // an 18dp row logo and a 20dp one share a copy; a 44dp tile and a 72dp header each take the next size up
        assertEquals(64, sizeBucket(47)); assertEquals(64, sizeBucket(53))
        assertEquals(128, sizeBucket(115))
        assertEquals(256, sizeBucket(189)); assertEquals(256, sizeBucket(256))
    }

    @Test fun theLeastRecentlyUsedGoFirst() {
        // (last used, bytes): a 10 KB budget keeps the newest that fit, deleting the older ones
        val files = listOf(100L to 4_000L, 300L to 4_000L, 200L to 4_000L, 400L to 4_000L)
        assertEquals(setOf(0, 2), overBudget(files, 10_000).toSet())
        assertEquals(emptyList<Int>(), overBudget(files, 16_000))
        assertEquals(setOf(0, 1, 2, 3), overBudget(files, 1_000).toSet())
    }
}
