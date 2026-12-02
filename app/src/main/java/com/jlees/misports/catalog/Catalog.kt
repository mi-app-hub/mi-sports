// The one way the app gets sports data: every page, widget, alert and the timeline ask here. Each question goes to the
// source that covers the league (Sources), and every answer goes through the records (Entities) on its way back:
// what it says about a team, player or tournament is kept, and what it leaves out is filled from what's kept (a
// player's photo where a scoreboard names only their flag). So the same team or player is the same everywhere, and
// each league's teams, each team's players and each tournament are known by their ids, whichever answer named them.
package com.jlees.misports.catalog

import com.jlees.misports.sports.*
import java.time.LocalDate
import java.time.YearMonth

object Catalog {
    /** The records; given their disk when the saved data loads (SportsData), kept in memory until then. */
    @Volatile var store: EntityStore = EntityStore()

    private fun src(l: League) = Sources.of(l)
    private fun now() = System.currentTimeMillis()

    // ---- games

    fun scoreboard(l: League, day: LocalDate): List<Game> = games(src(l).scoreboard(l, day))
    fun scoreboardNow(l: League): List<Game> = games(src(l).scoreboardNow(l))
    fun scoreboardMonth(l: League, month: YearMonth): List<Game> = games(src(l).scoreboardMonth(l, month))
    fun summary(l: League, id: String): GameDetail? = src(l).summary(l, id)?.let { d -> d.copyGame(games(listOf(d.game)).first()) }

    // ---- teams

    fun teams(l: League): List<Team> = src(l).teams(l).also { ts -> ts.forEach { learn(it) } }.map(::fill)
    fun team(l: League, id: String): TeamInfo? = src(l).team(l, id)?.also { learn(it.team) }?.let { TeamInfo(fill(it.team), it.record, it.standing) }
    fun schedule(l: League, teamId: String): List<Game> = games(src(l).schedule(l, teamId))

    /** A team's roster, which is also its list of players as it stands (who's left goes, who's joined comes). */
    fun roster(l: League, teamId: String): List<RosterGroup> = src(l).roster(l, teamId).also { groups ->
        val team = store.team(l, teamId) ?: TeamRecord(l, teamId, "")
        store.roster(team, groups.flatMap { g -> g.players.map { PlayerRecord(l, it.id, it.name, it.photo, teamId, g.title, it.jersey, seen = now()) } })
    }
    fun injuries(l: League, teamId: String) = src(l).injuries(l, teamId)
    fun teamStats(l: League, teamId: String) = src(l).teamStats(l, teamId)
    fun teamNews(l: League, teamId: String) = src(l).teamNews(l, teamId)
    fun standings(l: League): List<StandingsGroup> = src(l).standings(l).also { gs -> gs.forEach { g -> g.rows.forEach { learn(it.team) } } }

    /** Teams' seasons ("NBA:13"), kept 30 minutes and shared by the timeline's months (college teams) and the widgets. */
    private val seasons = Expiring<String, List<Game>>(30 * 60_000L)
    fun season(l: League, id: String): List<Game> = seasons.get("${l.name}:$id") { schedule(l, id) }
    /** Forgets the seasons kept, so the next ask fetches them again (a widget's refresh button). */
    fun forgetSeasons() = seasons.clear()

    // ---- players

    fun athlete(l: League, id: String): PlayerBio? = src(l).athlete(l, id)?.also { b ->
        store.add(PlayerRecord(l, b.id, b.name, b.photo, b.team?.id, seen = now()))
        b.team?.let { learn(it) }
    }
    fun overview(l: League, id: String) = src(l).overview(l, id)
    fun gameLog(l: League, id: String) = src(l).gameLog(l, id)
    fun career(l: League, id: String, seasons: Int = 5) = src(l).career(l, id, seasons)
    /** A player's matches in their last [tournaments] tournaments (tennis), newest first, and whether there are more. */
    fun playerMatches(l: League, id: String, tournaments: Int = 5): Matches? = src(l).playerMatches(l, id, tournaments)?.let { Matches(games(it.games), it.more) }

    // ---- tournaments

    /** Whether [l] has tournaments: events (tennis, golf, racing, fights), a postseason, or a cup. */
    fun hasTournaments(l: League) = l.kind != Kind.TEAMS || l.cup || l.mlbSportId != null || EspnTournaments.hasPostseason(l)

    /** Every league's tournaments learned (once a day: their lists are kept on disk), so search finds them at once. */
    fun learnTournaments() = League.entries.filter(::hasTournaments).forEach { l -> runCatching { tournaments(l) } }

    /**
     * [l]'s tournaments, newest first, kept so search finds them: every season under way, played or about to start, and
     * its events up to a month ahead (what's further off waits until it's close). A season no longer offered is forgotten.
     */
    fun tournaments(l: League): List<TournamentRef> {
        val listed = src(l).tournaments(l, YearMonth.now())
        store.seasonsAre(l, listed)
        listed.forEach { store.add(it.copy(seen = now())) }
        // events: those listed now (tennis: only what's on) and every one seen before
        val all = if (l.kind == Kind.TEAMS) listed else (listed + store.tournamentsIn(l)).distinctBy { it.key }
        return all.filter { it.start <= now() + SOON_MS }.sortedByDescending { it.sortKey }
    }

    /**
     * [t], every round. Built lately with a game on (a tournament page refreshing each minute while one is): only
     * today's scoreboard asked for again ([refreshTournament]), not the whole tournament (months of scoreboards).
     */
    fun tournament(t: TournamentRef): Tournament {
        val last = synchronized(built) { built[t.key] }
        val live = last != null && now() - last.first < 10 * 60_000L && last.second.games.any { it.state == GameState.LIVE }
        val fresh = if (live) refreshTournament(last!!.second) else buildTournament(t, games(src(t.league).tournamentGames(t)))
        synchronized(built) { built[t.key] = now() to fresh }
        return fresh
    }

    /** The tournaments built lately (the newest 8), with when. */
    private val built = object : LinkedHashMap<String, Pair<Long, Tournament>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, Tournament>>) = size > 8
    }

    /**
     * [before] again while a game of it is on: only the scoreboards of today and of the days its live games started
     * asked for (one small ask, where the whole tournament is months of them), their games put in place of the older.
     */
    private fun refreshTournament(before: Tournament): Tournament {
        val zone = java.time.ZoneId.systemDefault()
        val days = (before.games.filter { it.state == GameState.LIVE }.map { java.time.Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() } + LocalDate.now()).distinct()
        return withGames(before, days.flatMap { d -> runCatching { scoreboard(before.ref.league, d) }.getOrDefault(emptyList()) })
    }

    /** [before] with [fresh]'s games of it put in, each in place of its older copy (the rest of [fresh] left out). */
    fun withGames(before: Tournament, fresh: List<Game>): Tournament =
        buildTournament(before.ref, (before.games + fresh.filter { tournamentIdOf(it) == before.ref.id }).associateBy { it.key }.values.toList())

    /**
     * The id of the tournament [g] is part of: its event (a tennis or golf tournament, a race weekend, a fight card), or
     * its league's postseason (the Pro Bowl isn't part of the NFL's) or cup season.
     */
    internal fun tournamentIdOf(g: Game): String? = when {
        g.eventId != null && g.league.kind != Kind.TEAMS -> g.eventId
        g.league.cup && g.season != null -> "season-${g.season}"
        g.postseason && g.season != null && g.title?.contains("Pro Bowl", ignoreCase = true) != true -> "post-${g.season}"
        else -> null
    }

    /**
     * The tournament [g] is part of, if any: its event (a tennis or golf tournament, a race weekend, a fight card), or
     * its league's postseason or cup season.
     */
    fun tournamentOf(g: Game): TournamentRef? {
        val l = g.league
        val id = tournamentIdOf(g) ?: return null
        return store.tournament(l, id) ?: when {
            l.kind != Kind.TEAMS -> TournamentRef(l, id, g.title?.substringBefore(" · ") ?: l.title, g.start, g.start)
            else -> src(l).tournaments(l, YearMonth.now()).firstOrNull { it.id == id }
        }?.also { store.add(it.copy(seen = now())) }
    }

    // ---- search

    /** What's known already ([store]): teams, players and tournaments, at once, before any source answers. */
    fun searchKnown(q: String): List<Found> {
        val (teams, players, tournaments) = store.search(q)
        return tournaments.filter { it.start <= now() + SOON_MS }.map { Found.TournamentHit(it) } +
            teams.map { Found.TeamHit(Team(it.league, it.id, it.name, it.short, it.abbrev, it.logo), it.league.title) } +
            players.map { p -> Found.PlayerHit(p.id, p.name, listOfNotNull(p.teamId?.let { store.team(p.league, it)?.name }, p.league.short).joinToString(" · "), p.photo ?: headshotUrl(p.league, p.id), p.league) }
    }

    /**
     * Search's finds as its sections (tournaments, teams, players), each split into what most searches want and the rest
     * (behind Show More): a competition's latest two seasons; the first [keep] teams and players, the best known first
     * ([places]: each find's place in this search's answers).
     */
    fun sections(found: List<Found>, places: Map<String, Int> = emptyMap(), keep: Int = 8): List<Pair<List<Found>, List<Found>>> {
        val (latest, older) = latestFirst(found.filterIsInstance<Found.TournamentHit>().map { it.ref })
        val teams = popularFirst(found.filterIsInstance<Found.TeamHit>(), places)
        val players = popularFirst(found.filterIsInstance<Found.PlayerHit>(), places)
        return listOf(latest.map { Found.TournamentHit(it) } to older.map { Found.TournamentHit(it) }, teams.take(keep) to teams.drop(keep), players.take(keep) to players.drop(keep))
    }

    /**
     * [found] the best known first: by their place in this search's answers ([places]: ESPN's search ranks by
     * popularity, its finds before a later source's); those only the records know after them, by their best place in
     * an earlier search ([searchSource] keeps it); then by their league's reach; otherwise as they came.
     */
    fun <F : Found> popularFirst(found: List<F>, places: Map<String, Int> = emptyMap()): List<F> =
        found.sortedWith(compareBy({ places[it.key] ?: popOf(it)?.let { p -> ANSWERED + p } ?: Int.MAX_VALUE }, { it.league.reach }))

    /** Where the records' own places start: after every place in this search's answers (a source's are under 100 each). */
    private const val ANSWERED = 10_000

    private fun popOf(f: Found): Int? = when (f) {
        is Found.TeamHit -> store.team(f.league, f.team.id)?.pop
        is Found.PlayerHit -> store.player(f.league, f.id)?.pop
        is Found.TournamentHit -> null
    }

    /** What each source is asked for at first (of each kind), and when Show More asks again. */
    const val SEARCH_FIRST = 8
    const val SEARCH_MORE = 25

    /**
     * A source's finds, whether it had as many as it was asked for of a kind (so may have more), and each find's place in
     * its answer ([places], by key: a later source's after an earlier's).
     */
    class Finds(val found: List<Found>, val more: Boolean, val places: Map<String, Int>)

    /** One source's finds, kept and filled: at most [limit] of each kind. */
    fun searchSource(s: Source, q: String, limit: Int = SEARCH_FIRST): Finds {
        // each find's place in its source's answer, kept as how well known it is (a later source's after an earlier's)
        val base = Sources.all.indexOf(s) * 100
        val found = s.search(q, limit)
        found.filterIsInstance<Found.TeamHit>().forEachIndexed { i, f -> learn(f.team, pop = base + i) }
        found.filterIsInstance<Found.PlayerHit>().forEachIndexed { i, f -> store.add(PlayerRecord(f.league, f.id, f.name, f.image, pop = base + i, seen = now())) }
        found.filterIsInstance<Found.TournamentHit>().forEach { store.add(it.ref.copy(seen = now())) }
        val places = found.filterIsInstance<Found.TeamHit>().withIndex().associate { (i, f) -> f.key to base + i } +
            found.filterIsInstance<Found.PlayerHit>().withIndex().associate { (i, f) -> f.key to base + i }
        return Finds(found, found.count { it is Found.TeamHit } >= limit || found.count { it is Found.PlayerHit } >= limit, places)
    }

    /** For asking several things at once; grows as needed (a task waiting on another can't leave it queued forever). */
    val pool: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newCachedThreadPool()

    // ---- the records: learning from answers, and filling them in

    private fun learn(t: Team, pop: Int? = null) = store.add(TeamRecord(t.league, t.id, t.name, t.short, t.abbrev, t.logo, pop = pop, seen = now()))

    /** A team as the records have it: its logo where the answer had none. */
    private fun fill(t: Team): Team = store.team(t.league, t.id)?.let { r -> t.copy(logo = t.logo ?: r.logo) } ?: t

    /**
     * [gs], each side kept (a team, or an individual sport's player) and filled from what's kept; and each event's
     * tournament kept (a tennis or golf tournament, a race weekend, a fight card), so every one seen can be searched for
     * without asking for a list of them (ESPN's year of tennis is 20 MB and more).
     */
    private fun games(gs: List<Game>): List<Game> {
        val t = now()
        gs.forEach { g ->
            if (g.league.kind != Kind.TEAMS && g.eventId != null) g.title?.substringBefore(" · ")?.takeIf { it.isNotBlank() }
                ?.let { store.add(TournamentRef(g.league, g.eventId, it, g.start, g.start, seen = t)) }
            g.sides.forEach { s ->
                if (g.league.hasTeams) store.add(TeamRecord(g.league, s.id, s.name, s.short, s.abbrev, s.logo, s.color, seen = t))
                else if (!s.id.contains('-') && g.league.kind == Kind.MATCHES) store.add(PlayerRecord(g.league, s.id, s.name, null, seen = t))
            }
        }
        return gs.map { g -> g.copy(sides = g.sides.map { s -> fillSide(g.league, s) }) }
    }

    /** A side with what the records add: a team's logo where the answer had none; a player's known photo before their flag. */
    private fun fillSide(l: League, s: Side): Side = when {
        l.hasTeams -> if (s.logo != null) s else s.copy(logo = store.team(l, s.id)?.logo)
        // (only where the answer had no photo of its own: nothing, or just a flag)
        s.logo != null && "/flags/" !in s.logo.substringBefore('\n') -> s
        else -> store.player(l, s.id)?.photo?.let { photo -> s.copy(logo = withFallback(photo, s.logo?.substringAfterLast('\n'))) } ?: s
    }
}

private fun GameDetail.copyGame(g: Game) = GameDetail(g, box, teamStats, leaders, plays, odds, winChance, info, spot, rink, court, pitch)
