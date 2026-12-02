// Where mi. Sports' data comes from: ESPN's public, keyless JSON, asked for straight from the phone. Each call sends only
// what it needs (a league, a day, a team or player id), with no cookies and the platform's own user agent. Reading the
// answers is EspnParse's; this file is the addresses and the one HTTP helper every source (league/ too) uses. ESPN sends
// no ETag or Last-Modified (only max-age of a few seconds), so there's nothing to revalidate: each ask is a fresh fetch.
package com.jlees.misports.sports

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPInputStream

/** ESPN (or another source) answered, but not with what was asked: 4xx "it has none of this", 5xx "it failed". */
class HttpStatus(val code: Int) : IOException("HTTP $code") {
    /** It has none of this (a league without team stats, a player without a career page): no use trying again. */
    val missing get() = code in 400..499
}

object Http {
    /** The text at [url]; throws IOException on any failure (no network, a timeout, an error status). Never on the main thread. */
    fun get(url: String): String = stream(url) { it.readBytes().decodeToString() }

    /** [read] given the answer at [url] as it arrives (for big ones, read without holding them whole). Same failures as [get]. */
    fun <T> stream(url: String, read: (java.io.InputStream) -> T): T {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 30_000
            c.setRequestProperty("Accept-Encoding", "gzip")
            c.setRequestProperty("Accept", "application/json")
            val code = c.responseCode
            if (code !in 200..299) throw HttpStatus(code)
            return (if (c.contentEncoding == "gzip") GZIPInputStream(c.inputStream) else c.inputStream).use(read)
        } finally { c.disconnect() }
    }

}

/**
 * Answers kept for [ttlMs]: each key is fetched at most that often. A fetch that fails gives the last good answer if
 * there is one (without counting as fresh), else the failure. At most [max] keys are kept (the least recently used go).
 */
class Expiring<K, V>(private val ttlMs: Long, private val max: Int = Int.MAX_VALUE) {
    private val held = object : LinkedHashMap<K, Pair<Long, V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Pair<Long, V>>) = size > max
    }
    fun get(key: K, fetch: () -> V): V {
        val last = synchronized(this) { held[key] }
        if (last != null && System.currentTimeMillis() - last.first < ttlMs) return last.second
        val v = try { fetch() } catch (e: Exception) { return last?.second ?: throw e }
        synchronized(this) { held[key] = System.currentTimeMillis() to v }
        return v
    }

    /** Forgets everything kept: the next ask for each key fetches it again. */
    fun clear() = synchronized(this) { held.clear() }
}

object Espn {
    private const val SITE = "https://site.api.espn.com/apis/site/v2/sports"
    private const val CORE = "https://site.web.api.espn.com/apis/common/v3/sports"
    private val DAY = DateTimeFormatter.BASIC_ISO_DATE

    fun dayKey(d: LocalDate): String = d.format(DAY)

    /**
     * Pages' answers (a team's schedule, roster, stats, news; a player's bio, log, career), kept 2 minutes: a page's tabs
     * and its search share one fetch, and going back to a tab doesn't fetch again; on disk too (Saved), for when the
     * network fails. Live scores (scoreboards, a game's summary) never come from here.
     */
    private val recent = Expiring<String, String>(120_000L, max = 20)
    private fun page(url: String) = recent.get(url) { Saved.get(url) }

    private fun base(l: League) = "$SITE/${l.sport}/${l.slug}"
    private fun withQuery(l: League, url: String) = if (l.query.isEmpty()) url else url + (if ('?' in url) "&" else "?") + l.query

    fun scoreboard(l: League, day: LocalDate): List<Game> = parseScoreboard(Http.get(withQuery(l, "${base(l)}/scoreboard?dates=${dayKey(day)}")), l)
    /** What's on now or next (the league's own idea of "today", for golf and racing, whose events span days). */
    fun scoreboardNow(l: League): List<Game> = parseScoreboard(Http.get(withQuery(l, "${base(l)}/scoreboard")), l)
    /**
     * A whole month of a league (dates=YYYYMM; ESPN refuses day ranges), up to 1,000 games: enough for every pro league.
     * College leagues use their teams' schedules instead (monthFromSchedules).
     */
    fun scoreboardMonth(l: League, month: java.time.YearMonth, keep: Boolean = false): List<Game> = synchronized(monthLock) {
        val url = "${base(l)}/scoreboard?dates=${"%04d%02d".format(month.year, month.monthValue)}&limit=1000"
        // [keep]: a tournament's month, once it's over, read from disk (a finished postseason opened again asks nothing)
        if (keep && Saved.settled(month.atEndOfMonth())) parseScoreboard(Saved.get(url, freshForMs = Saved.SETTLED_MS), l)
        else Http.stream(url) { parseScoreboard(parseJson(it), l) }
    }
    /**
     * Months are fetched one at a time: a big league's month is megabytes of JSON (an NBA November, 215 games, about
     * 5 MB), and the timeline asks for three at once. Read together they'd fill memory and stall the screen while it's
     * cleared; one after another, each is read as it arrives and let go before the next.
     */
    private val monthLock = Any()
    fun summary(l: League, id: String): GameDetail? = parseSummary(Saved.get("${base(l)}/summary?event=$id", keepEveryMs = 60_000), l)

    fun teams(l: League): List<Team> = parseTeams(page("${base(l)}/teams?limit=1000"), l)
    fun team(l: League, id: String): TeamInfo? = parseTeamInfo(page("${base(l)}/teams/$id"), l)

    /**
     * A team's season: ESPN's schedule, or where that fails on ESPN's side (rugby's always does) the league's scoreboards
     * for the years around now, the team's games picked out. (ponytail: a year's scoreboard holds at most 1,000 games,
     * so a league that big would come back short; only used when the schedule itself fails.)
     */
    fun schedule(l: League, id: String): List<Game> = try {
        parseSchedule(page("${base(l)}/teams/$id/schedule"), l)
    } catch (e: HttpStatus) {
        if (e.missing) throw e
        val y = LocalDate.now().year
        val years = (y - 1..y + 1).map { yr -> runCatching { parseScoreboard(page("${base(l)}/scoreboard?dates=$yr&limit=1000"), l) } }
        if (years.all { it.isFailure }) throw e
        teamSeason(years.flatMap { it.getOrDefault(emptyList()) }, id)
    }
    fun roster(l: League, id: String): List<RosterGroup> = parseRoster(page("${base(l)}/teams/$id/roster"))
    fun injuries(l: League, teamId: String): List<Injury> = parseInjuries(page("${base(l)}/injuries"), teamId)
    fun teamStats(l: League, id: String): List<Pair<String, String>> = parseTeamStats(page("${base(l)}/teams/$id/statistics"))
    fun teamNews(l: League, id: String): List<Article> = parseNews(page("${base(l)}/news?team=$id&limit=20"))
    fun standings(l: League): List<StandingsGroup> = parseStandings(page("https://site.api.espn.com/apis/v2/sports/${l.sport}/${l.slug}/standings"), l)

    fun athlete(l: League, id: String): PlayerBio? = parseAthlete(page("$CORE/${l.sport}/${l.slug}/athletes/$id"), l)
    fun overview(l: League, id: String) = parseOverview(page("$CORE/${l.sport}/${l.slug}/athletes/$id/overview"))
    fun gameLog(l: League, id: String): StatTable? = parseGameLog(page("$CORE/${l.sport}/${l.slug}/athletes/$id/gamelog"))
    fun career(l: League, id: String, seasons: Int): List<StatTable> =
        if (l.sport == "tennis") tennisCareer(l, id, seasons) else parseCareer(page("$CORE/${l.sport}/${l.slug}/athletes/$id/stats"))

    // ---- tennis players: ESPN's site API has no career or game log for them (its /stats is a 404, its game log empty),
    // its core API has both

    private fun coreBase(l: League) = "https://sports.core.api.espn.com/v2/sports/${l.sport}/leagues/${l.slug}"

    /**
     * A tennis player's singles record, season by season, their latest [seasons] (each its own ask; the table says when
     * there are more, back to their debut, as far as ESPN keeps them: 2007), newest first, then their career's. Asked at
     * once; a past season's is kept on disk a month (it doesn't change), and a season they didn't play (a 404) is left out.
     */
    private fun tennisCareer(l: League, id: String, seasons: Int): List<StatTable> {
        val year = LocalDate.now().year
        val debut = runCatching { parseJson(page("${coreBase(l)}/athletes/$id"))["debutYear"].num?.toInt() }.getOrNull() ?: (year - 10)
        val years = (year downTo maxOf(debut, 2007)).toList()
        val rows = years.take(seasons).map { y ->
            val url = "${coreBase(l)}/seasons/$y/types/2/athletes/$id/statistics"
            com.jlees.misports.catalog.Catalog.pool.submit<Pair<String, String>?> {
                runCatching { "$y" to if (y == year) page(url) else Saved.get(url, freshForMs = 30 * 24 * 3_600_000L) }.getOrNull()
            }
        }.mapNotNull { runCatching { it.get(20, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull() }
        return listOfNotNull(parseTennisCareer(rows + ("Career" to page("${coreBase(l)}/athletes/$id/statistics")))?.let { t ->
            StatTable(t.title, t.labels, t.rows, more = years.size > seasons)
        })
    }

    /**
     * A tennis player's matches in their last [tournaments] tournaments, newest first. Their event log names the
     * tournaments (newest first), each tournament's start date comes from its own answer, and a day's scoreboard holds
     * every match of the tournaments on then: about two asks a tournament, where match by match would be a hundred.
     * A tournament's date, and a finished tournament's draw, are read from disk once kept (they don't change), so Show
     * More asks only for the tournaments it adds. [Matches.more]: their log names more tournaments than these.
     */
    fun tennisMatches(l: League, id: String, tournaments: Int = 5): Matches {
        val log = parseEventLog(page("${coreBase(l)}/athletes/$id/eventlog"))
        val days = log.take(tournaments).mapNotNull { e ->
            runCatching { parseJson(Saved.get("${coreBase(l)}/events/$e", freshForMs = Saved.SETTLED_MS))["date"].str?.take(10) }.getOrNull()
        }.distinct()
        val games = days.flatMap { d ->
            // (a tournament's draw is settled two weeks after it starts)
            val over = runCatching { Saved.settled(LocalDate.parse(d).plusDays(14)) }.getOrDefault(false)
            val url = withQuery(l, "${base(l)}/scoreboard?dates=${d.replace("-", "")}")
            runCatching { parseScoreboard(if (over) Saved.get(url, freshForMs = Saved.SETTLED_MS) else page(url), l) }.getOrDefault(emptyList())
        }.filter { g -> g.sides.any { it.id == id || it.id.split('-').contains(id) } }.distinctBy { it.id }.sortedByDescending { it.start }
        return Matches(games, more = log.size > tournaments)
    }

    /** ESPN's teams and players named like [q]. */
    fun search(q: String, limit: Int): List<Found> = parseSearch(Http.get("https://site.web.api.espn.com/apis/search/v2?query=${URLEncoder.encode(q, "UTF-8")}&limit=$limit"))
}
