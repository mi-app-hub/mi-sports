// ESPN's tournaments: a tennis season's events, golf tournaments, race weekends and fight cards (from the league's
// calendar), each league's postseason (the NFL playoffs and the Super Bowl, March Madness, the College Football Playoff
// and bowls, the NBA, NHL, MLB, WNBA and MLS playoffs), and the cups (the FA Cup, the Champions League and the other
// European cups, the World Cup) whose whole season is one. Each is found by its league and year, its games fetched
// when it's opened, by the route ESPN serves that kind by (pure parsers below, tested in CatalogTest).
package com.jlees.misports.sports

import com.jlees.misports.catalog.Seasons
import com.jlees.misports.catalog.TournamentRef
import java.time.LocalDate
import java.time.YearMonth

object EspnTournaments {
    private const val SITE = "https://site.api.espn.com/apis/site/v2/sports"
    private fun base(l: League) = "$SITE/${l.sport}/${l.slug}"

    /**
     * A league's postseason: its name ([name] and the season), what else it's called, its seasons (back to the first ESPN
     * has its games for), and how its games are found: by week, by month, or in one ask (with [query]).
     */
    private class Post(val name: String, val aliases: List<String>, val seasons: Seasons, val months: List<Int> = emptyList(), val weeks: Int = 0, val query: String? = null)

    // (a season is ESPN's: the year it starts for football and the cups, the year it ends for basketball and hockey)
    private val posts = mapOf(
        League.NFL to Post("NFL Playoffs", listOf("Super Bowl", "Wild Card", "Divisional Round", "AFC Championship", "NFC Championship"), Seasons(2000, opens = 13), weeks = 5),
        League.CFB to Post("College Football Playoff & Bowls", listOf("CFP", "Bowl Games", "Bowl Season", "National Championship"), Seasons(2002, opens = 12), query = "groups=80"),
        League.MCBB to Post("NCAA Tournament", listOf("March Madness", "Final Four", "Sweet 16", "Elite Eight"), Seasons(2009, opens = 3, skip = setOf(2020)), query = "groups=100"),
        League.WCBB to Post("NCAA Women's Tournament", listOf("March Madness", "Women's Final Four"), Seasons(2005, opens = 3, skip = setOf(2020)), query = "groups=100"),
        League.CBASE to Post("College World Series", listOf("NCAA Baseball Tournament", "CWS", "Super Regionals"), Seasons(2010, opens = 6, skip = setOf(2020)), months = listOf(5, 6)),
        League.NBA to Post("NBA Playoffs", listOf("NBA Finals", "Conference Finals"), Seasons(1970, opens = 4), months = listOf(4, 5, 6)),
        League.WNBA to Post("WNBA Playoffs", listOf("WNBA Finals"), Seasons(2000, opens = 9), months = listOf(8, 9, 10)),
        League.NHL to Post("Stanley Cup Playoffs", listOf("Stanley Cup", "NHL Playoffs", "Stanley Cup Final"), Seasons(1994, opens = 4, skip = setOf(2005)), months = listOf(4, 5, 6)),
        League.MLB to Post("MLB Postseason", listOf("World Series", "ALCS", "NLCS", "ALDS", "NLDS", "Wild Card Series", "MLB Playoffs"), Seasons(1993, opens = 10, skip = setOf(1994)), months = listOf(9, 10, 11)),
        League.MLS to Post("MLS Cup Playoffs", listOf("MLS Cup"), Seasons(2005, opens = 10), months = listOf(10, 11, 12)),
        League.NWSL to Post("NWSL Playoffs", listOf("NWSL Championship"), Seasons(2013, opens = 11, skip = setOf(2020)), months = listOf(8, 9, 10, 11)),
        League.GLEAGUE to Post("G League Playoffs", listOf("G League Finals"), Seasons(2019, opens = 4, skip = setOf(2020)), months = listOf(3, 4)),
    )

    /** A cup's seasons (each the year it starts): back to the first ESPN has, a World Cup's every four years. */
    private val cups = mapOf(
        League.FACUP to Seasons(2002, opens = 11), League.UCL to Seasons(2001, opens = 9), League.UEL to Seasons(2009, opens = 9),
        League.UECL to Seasons(2021, opens = 9), League.WORLDCUP to Seasons(1994, opens = 6, every = 4),
        League.RUGBYWC to Seasons(2003, opens = 9, every = 4), League.FIBA to Seasons(2026, opens = 9),
    )

    fun hasPostseason(l: League) = l in posts

    /**
     * [l]'s tournaments by [now], newest first: every postseason or cup season under way, played or about to start (a
     * list made here, no ask); the events on its calendar (golf, racing, fights: one small ask a day) or on now (tennis).
     */
    fun index(l: League, now: YearMonth): List<TournamentRef> = when {
        // tennis: the current scoreboard's events (this week's and next), a few KB, where the year's scoreboard is every
        // match of the year (20 MB and more); the ones before are those seen so far (Catalog keeps them)
        l.sport == "tennis" -> parseTennisEvents(Saved.get("${base(l)}/scoreboard", freshForMs = 6 * 3_600_000L), l)
        l.kind != Kind.TEAMS -> parseCalendar(Saved.get("${base(l)}/scoreboard", freshForMs = DAY), l)
        l.cup -> cups[l]?.upTo(now).orEmpty().map { y -> TournamentRef(l, "season-$y", "${l.title} ${seasonLabel(l, y)}") }
        else -> posts[l]?.let { p -> p.seasons.upTo(now).map { y -> TournamentRef(l, "post-$y", "${p.name} ${seasonLabel(l, y)}", aliases = p.aliases) } }.orEmpty()
    }.sortedByDescending { it.sortKey }

    /** Every game of [t]. */
    fun games(t: TournamentRef): List<Game> {
        val l = t.league
        val year = t.id.substringAfterLast('-').toIntOrNull()
        return when {
            t.id.startsWith("post-") && year != null -> postseason(l, year)
            t.id.startsWith("season-") && year != null -> cupSeason(l, year)
            else -> event(t)
        }
    }

    /** A tennis event, golf tournament, race weekend or fight card: its day's scoreboard holds all of it (from disk once it's over). */
    private fun event(t: TournamentRef): List<Game> {
        fun day(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneOffset.UTC).toLocalDate()
        val start = if (t.start > 0) day(t.start) else LocalDate.now()
        val over = Saved.settled(if (t.end > 0) day(t.end) else start.plusDays(14))
        return parseScoreboard(Saved.get("${base(t.league)}/scoreboard?dates=${Espn.dayKey(start)}", freshForMs = if (over) Saved.SETTLED_MS else 0), t.league).filter { it.eventId == t.id }
    }

    /** A league's postseason [year]: by week (the NFL), in one ask (college), or by month with only its postseason games. */
    private fun postseason(l: League, year: Int): List<Game> {
        val p = posts[l] ?: return emptyList()
        // a postseason over (every one's done within three months of opening) is read from disk: it won't change
        val keep = if (Saved.settled(p.seasons.opensIn(year).plusMonths(2).atEndOfMonth())) Saved.SETTLED_MS else 0
        val games = when {
            p.weeks > 0 -> (1..p.weeks).flatMap { w -> runCatching { parseScoreboard(Saved.get("${base(l)}/scoreboard?dates=$year&seasontype=3&week=$w", freshForMs = keep), l) }.getOrDefault(emptyList()) }
            p.months.isEmpty() -> parseScoreboard(Saved.get("${base(l)}/scoreboard?dates=$year&seasontype=3&limit=500" + (p.query?.let { "&$it" } ?: ""), freshForMs = keep), l)
            // (2020's NBA and NHL playoffs were played in the summer)
            else -> (if (year == 2020 && (l == League.NBA || l == League.NHL)) (7..10).toList() else p.months).flatMap { m ->
                runCatching { Espn.scoreboardMonth(l, YearMonth.of(year, m), keep = true) }.getOrDefault(emptyList())
            }
        }
        // (the Pro Bowl comes in the NFL's postseason weeks, and isn't part of it)
        return games.filter { it.postseason && it.title?.contains("Pro Bowl", ignoreCase = true) != true }
    }

    /** A cup's season [year] (the year it starts): every round, month by month from August to the next July. */
    private fun cupSeason(l: League, year: Int): List<Game> {
        val months = if (l == League.WORLDCUP || l == League.FIBA || l == League.RUGBYWC) (1..12).map { YearMonth.of(year, it) }
            else (8..12).map { YearMonth.of(year, it) } + (1..7).map { YearMonth.of(year + 1, it) }
        return months.filter { !it.isAfter(YearMonth.now().plusMonths(1)) }
            .flatMap { m -> runCatching { Espn.scoreboardMonth(l, m, keep = true) }.getOrDefault(emptyList()) }
    }

    /**
     * "2025-26" for a season across two years: the NFL's and the cups' named by the year they start, the NBA's, NHL's and
     * G League's by the year they end; "2026" for one within a year (college basketball's by its March).
     */
    fun seasonLabel(l: League, year: Int): String = when (l) {
        League.NFL, League.CFB, League.FACUP, League.UCL, League.UEL, League.UECL -> "$year-%02d".format((year + 1) % 100)
        League.NBA, League.NHL, League.GLEAGUE -> "${year - 1}-%02d".format(year % 100)
        else -> "$year"
    }

    private const val DAY = 24 * 3_600_000L

    /** A tennis season's scoreboard ("dates=2026"): its events, each a tournament. */
    fun parseTennisEvents(text: String, l: League): List<TournamentRef> = parseJson(text)["events"].list.mapNotNull { e ->
        val id = e["id"].str ?: return@mapNotNull null
        TournamentRef(l, id, e["name"].str ?: return@mapNotNull null, espnTime(e["date"].str), espnTime(e["endDate"].str))
    }

    /** A golf, racing or MMA league's calendar (its scoreboard's): each event, by the id in its link. */
    fun parseCalendar(text: String, l: League): List<TournamentRef> = parseJson(text)["leagues"][0]["calendar"].list.mapNotNull { c ->
        val id = c["id"].str ?: c["event"]["\$ref"].str?.substringAfter("/events/")?.substringBefore('?') ?: return@mapNotNull null
        TournamentRef(l, id, c["label"].str ?: return@mapNotNull null, espnTime(c["startDate"].str), espnTime(c["endDate"].str))
    }
}
