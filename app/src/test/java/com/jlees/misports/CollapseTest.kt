package com.jlees.misports

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import com.jlees.misports.pages.Collapse
import org.junit.Assert.assertEquals
import org.junit.Test

/** A page's big header folding with its list: scrolling up folds it first, back at the top it opens. */
class CollapseTest {
    @Test fun scrollingUpFoldsFirstAndPastTheTopOpens() {
        val c = Collapse().apply { range = 100f }
        val fold = c.connection()
        // finger up 30: all of it folds the header, none reaches the list
        assertEquals(Offset(0f, -30f), fold.onPreScroll(Offset(0f, -30f), NestedScrollSource.UserInput))
        assertEquals(30f, c.offset, 0f)
        // up 100 more: 70 finishes the fold, the other 30 is the list's
        assertEquals(Offset(0f, -70f), fold.onPreScroll(Offset(0f, -100f), NestedScrollSource.UserInput))
        assertEquals(1f, c.progress, 0f)
        // scrolling down doesn't open it before the list is back at its top
        assertEquals(Offset.Zero, fold.onPreScroll(Offset(0f, 40f), NestedScrollSource.UserInput))
        // what the list couldn't take (it's at its top) opens it
        assertEquals(Offset(0f, 40f), fold.onPostScroll(Offset.Zero, Offset(0f, 40f), NestedScrollSource.UserInput))
        assertEquals(60f, c.offset, 0f)
        // a header with nothing to fold takes nothing
        assertEquals(Offset.Zero, Collapse().connection().onPreScroll(Offset(0f, -30f), NestedScrollSource.UserInput))
    }
}
