// What you follow (teams, players, leagues), and the scoreboards last fetched (shown at once at launch, then
// refreshed). One copy per process (SportsData), shared by the app, the background check, the live notification and
// the widgets, so they all see the same follows and scores.
package com.jlees.misports.sports

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jlees.misports.data.JsonStore
import com.jlees.misports.data.Saver
import com.jlees.misports.data.Settings
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/** Teams (follows.json), players (follow_players.json) and whole leagues (follow_leagues.json) you follow. */
class FollowStore(private val store: JsonStore) {
    var teams by mutableStateOf<List<Team>>(emptyList()); private set
    var players by mutableStateOf<List<Player>>(emptyList()); private set
    var leagues by mutableStateOf<List<League>>(emptyList()); private set
    val all: Follows get() = Follows(teams, players, leagues)

    private val teamSer = ListSerializer(Team.serializer())
    private val playerSer = ListSerializer(Player.serializer())
    private val leagueSer = ListSerializer(League.serializer())
    val savers = listOf(
        Saver(300, { teams }) { store.write("follows", teamSer, it) },
        Saver(300, { players }) { store.write("follow_players", playerSer, it) },
        Saver(300, { leagues }) { store.write("follow_leagues", leagueSer, it) },
    )

    fun load() {
        teams = store.read("follows", teamSer).orEmpty().distinctBy { it.key }
        players = store.read("follow_players", playerSer).orEmpty().distinctBy { it.key }
        leagues = store.read("follow_leagues", leagueSer).orEmpty().distinct()
    }

    fun isFollowed(t: Team) = teams.any { it.key == t.key }
    fun isFollowed(p: Player) = players.any { it.key == p.key }
    fun isFollowed(l: League) = l in leagues

    fun follow(t: Team) { if (!isFollowed(t)) teams = teams + t }
    fun follow(p: Player) { if (!isFollowed(p)) players = players + p }
    fun follow(l: League) { if (!isFollowed(l)) leagues = leagues + l }

    /** Unfollows, returning where it was (for Undo's [put]), or -1. */
    fun unfollow(t: Team): Int = teams.indexOfFirst { it.key == t.key }.also { i -> if (i >= 0) teams = teams.filterIndexed { j, _ -> j != i } }
    fun unfollow(p: Player): Int = players.indexOfFirst { it.key == p.key }.also { i -> if (i >= 0) players = players.filterIndexed { j, _ -> j != i } }
    fun unfollow(l: League): Int = leagues.indexOf(l).also { i -> if (i >= 0) leagues = leagues.filterIndexed { j, _ -> j != i } }

    fun put(t: Team, at: Int) { if (!isFollowed(t)) teams = teams.toMutableList().apply { add(at.coerceIn(0, size), t) } }
    fun put(p: Player, at: Int) { if (!isFollowed(p)) players = players.toMutableList().apply { add(at.coerceIn(0, size), p) } }
    fun put(l: League, at: Int) { if (!isFollowed(l)) leagues = leagues.toMutableList().apply { add(at.coerceIn(0, size), l) } }

    /** A backup's follows joined to yours (yours stay as they are). */
    fun addAll(f: Follows) {
        teams = (teams + f.teams).distinctBy { it.key }
        players = (players + f.players).distinctBy { it.key }
        leagues = (leagues + f.leagues).distinct()
    }

    /** A team's newer name or logo from a fresh answer (they change between seasons). */
    fun refreshDetails(fresh: Team) { if (teams.any { it.key == fresh.key && it != fresh }) teams = teams.map { if (it.key == fresh.key) fresh else it } }
    /** A player's newer team or photo (a trade moves their games). */
    fun refreshDetails(fresh: Player) { if (players.any { it.key == fresh.key && it != fresh }) players = players.map { if (it.key == fresh.key) fresh else it } }
}

class ScoresStore(private val store: JsonStore) {
    /** "NBA:20261126" → that day's scoreboard. */
    val boards = mutableStateMapOf<String, Scoreboard>()
    private val ser = MapSerializer(String.serializer(), Scoreboard.serializer())
    // a cache, so it's written rarely: a minute after a change (and when the app leaves the screen), only the days
    // around today
    val saver = Saver(60_000, { boards.toMap() }) { m -> store.write("scores", ser, m.filterValues { it.day >= Espn.dayKey(LocalDate.now().minusDays(2)) }) }

    fun load() { store.read("scores", ser)?.let { boards.putAll(it) } }
    fun key(l: League, day: LocalDate) = "${l.name}:${Espn.dayKey(day)}"
    operator fun get(l: League, day: LocalDate): Scoreboard? = boards[key(l, day)]
    fun put(b: Scoreboard) { boards["${b.league.name}:${b.day}"] = b }

    // ---- months and season schedules for the calendar: kept in memory only (they're big), refetched hourly

    /** A month's games you follow, and when they were fetched. */
    class Month(val games: List<Game>, val fetchedAt: Long)
    val months = mutableStateMapOf<YearMonth, Month>()
    /** "NBA:13" → (when, that team's season), shared by every month that needs it. */
    val schedules = HashMap<String, Pair<Long, List<Game>>>()

    companion object {
        /** A league's day, fetched now (off the main thread; throws on failure, so the last good one stays). */
        fun fetch(l: League, day: LocalDate) = Scoreboard(l, Espn.dayKey(day), Espn.scoreboard(l, day), System.currentTimeMillis())
    }
}

/** The process's one copy of the saved data (the app, the background check and the widgets all use it). */
object SportsData {
    @Volatile private var loaded: Loaded? = null
    class Loaded(ctx: Context) {
        val store = JsonStore(File(ctx.filesDir, "data"))
        val follows = FollowStore(store)
        val scores = ScoresStore(store)
        /** Settings as last saved: what the background work and widgets go by (the app keeps its own live copy). */
        val settings: Settings get() = store.read("settings", Settings.serializer())?.sanitized() ?: Settings()
        init { follows.load(); scores.load() }
    }

    /** Loads on first use: call off the main thread. */
    fun get(ctx: Context): Loaded = loaded ?: synchronized(this) { loaded ?: Loaded(ctx.applicationContext).also { loaded = it } }
}

/** A list of [T] saved under [key] (small state: which alerts were sent, pins waiting for kickoff). */
internal fun <T> JsonStore.list(key: String, s: KSerializer<T>): List<T> = read(key, ListSerializer(s)).orEmpty()
internal fun <T> JsonStore.putList(key: String, s: KSerializer<T>, v: List<T>) = write(key, ListSerializer(s), v)
