// The pages sheet's model: the pages that can be opened (Following, Search, a league, team, player or game) and their
// stack, with each page's search text kept for coming back to it. Pure, tested in NavigationTest; SportsViewModel holds
// the stack, PagesView draws it.
package com.jlees.misports

import com.jlees.misports.sports.*

/**
 * The pages sheet's stack: its [pages], and the search text left on each page under the top one ([below], one per page
 * but the top: the top one's text is the search Pill's own). Going back puts a page's search back as it was left.
 */
data class PageStack(val pages: List<Page> = emptyList(), val below: List<String> = emptyList()) {
    /** [p] on top; [query] is the search text of the page that was on top, kept for coming back to it. */
    fun push(p: Page, query: String) = PageStack(pages + p, if (pages.isEmpty()) emptyList() else below + query)

    /** The top page gone: the stack under it, and the search text to put back in the Pill. */
    fun pop(): Pair<PageStack, String> = PageStack(pages.dropLast(1), below.dropLast(1)) to below.lastOrNull().orEmpty()
}

sealed interface Page {
    /** Everything you follow (the left edge button). */
    data object Following : Page
    /** Every league, to follow it or its teams (⋮ › Leagues & Standings); its search finds leagues. */
    data object Leagues : Page
    /** Everything there is to follow (the +, Following's Search All): the leagues to browse, and a search of every team,
     *  player and league, the keyboard up at once. */
    data object Search : Page
    data class LeaguePage(val league: League) : Page
    data class TeamPage(val team: Team) : Page
    data class PlayerPage(val league: League, val id: String, val name: String) : Page
    /** A tournament: its bracket, who's in it, its games. */
    data class TournamentPage(val ref: com.jlees.misports.catalog.TournamentRef) : Page
    /** [seed]: the game as the list that opened it had it (shown at once, and all there is for some events). */
    data class GamePage(val league: League, val id: String, val seed: Game? = null) : Page
}
