// A game's periods: what each is called (a play's "Q3", "2nd Half", "Set 4"), how many there are before extra time,
// and the line score a game's page shows (each side's score in each, when they can be trusted). Pure, tested in
// ScoresRulesTest.
package com.jlees.misports.sports

/** A period's name: "Q3", "P2", "2nd Half", "Top 5". */
internal fun periodName(league: League, n: Int) = when (league.sport) {
    "football", "basketball" -> if (league == League.MCBB) (if (n <= 2) "H$n" else "OT${n - 2}") else if (n <= 4) "Q$n" else "OT${if (n > 5) n - 4 else ""}"
    "hockey" -> if (n <= 3) "P$n" else "OT"
    "soccer", "rugby", "rugby-league" -> if (n == 1) "1st Half" else if (n == 2) "2nd Half" else "ET"
    "baseball" -> "Inn $n"
    "australian-football", "lacrosse", "field-hockey" -> if (n <= 4) "Q$n" else "OT"
    "volleyball" -> "Set $n"
    else -> "$n"
}

/**
 * A game's scoring by period, as its page's table shows it: a label per period ("Q1", "H2", "P3", "7", "S4"), each
 * side's row, and each side's total (its score; for tennis, the sets it's won).
 */
class LineScore(val labels: List<String>, val rows: List<Pair<Side, List<String>>>, val totals: List<String>)

/** How many periods a game of [l] has before any extra time (football's 4 quarters, hockey's 3 periods, baseball's 9 innings…). */
internal fun regularPeriods(l: League) = when (l.sport) {
    "football", "australian-football", "lacrosse", "field-hockey" -> 4
    "basketball" -> if (l == League.MCBB) 2 else 4
    "hockey" -> 3
    "soccer", "rugby-league" -> 2
    "baseball" -> 9
    "volleyball" -> 3
    else -> 0
}

/** A period's column label: short enough for a table ("Q1", "OT", "H2", "ET", "P3", "7", "S4"). */
internal fun periodLabel(l: League, n: Int): String {
    val reg = regularPeriods(l)
    return when (l.sport) {
        "baseball" -> "$n"
        "volleyball" -> "S$n"
        "hockey" -> if (n <= reg) "P$n" else if (n == reg + 1) "OT" else "SO"
        "soccer", "rugby-league" -> if (n <= reg) "H$n" else "ET"
        else -> if (l == League.MCBB && n <= reg) "H$n" else if (n <= reg) "Q$n" else if (n == reg + 1) "OT" else "OT${n - reg}"
    }
}

/**
 * [g]'s line score, or null when there's nothing worth a table: before it starts, a sport without periods, or periods
 * that don't add up to the score. Rugby union has none: ESPN's "periods" there are running totals, often with no
 * half-time score (a 40-34 game as 0, 40). Volleyball's are each set's points (its score is sets won), so they're taken
 * as they are. Extra-time periods nobody scored in (unused slots ESPN lists anyway) are left out.
 */
fun lineScore(g: Game): LineScore? {
    val sides = listOfNotNull(g.away, g.home)
    // tennis: each set's games ("7⁴" with its tiebreak), the total the sets each has won
    if (g.league.sport == "tennis") {
        if (g.state == GameState.PRE || g.sides.size != 2 || g.sides.any { it.sets.isEmpty() }) return null
        val (a, b) = g.sides
        fun games(v: String) = v.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        val sets = minOf(a.sets.size, b.sets.size)
        // a set counts once it's decided (the one being played, still open, doesn't)
        fun won(me: Side, other: Side) = (0 until sets).count { i -> val m = games(me.sets[i]); val o = games(other.sets[i]); m > o && (m >= 6 && m - o >= 2 || m == 7) }
        return LineScore((1..maxOf(a.sets.size, b.sets.size)).map { "$it" }, g.sides.map { it to it.sets }, listOf("${won(a, b)}", "${won(b, a)}"))
    }
    if (g.state == GameState.PRE || g.league.sport == "rugby" || sides.size != 2 || sides.any { it.periods.isEmpty() }) return null
    val n = sides.maxOf { it.periods.size }
    var rows = sides.map { s -> s.periods + List(n - s.periods.size) { "" } }
    var keep = n
    while (keep > regularPeriods(g.league) && rows.all { (it[keep - 1].toIntOrNull() ?: 0) == 0 }) keep--
    rows = rows.map { it.take(keep) }
    if (keep < 2) return null
    if (g.league.sport != "volleyball" && sides.zip(rows).any { (s, r) -> r.sumOf { it.toIntOrNull() ?: 0 } != s.score?.toIntOrNull() }) return null
    return LineScore((1..keep).map { periodLabel(g.league, it) }, sides.zip(rows), sides.map { it.score ?: "" })
}
