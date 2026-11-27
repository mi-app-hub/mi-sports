// Every league mi. Sports shows, with where ESPN keeps it. The saved name (@SerialName) never changes: follows, the
// home page's chip and widgets store it.
package com.jlees.misports.sports

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How a league's events are shaped, which decides how they're drawn. */
enum class Kind {
    /** Two teams, home and away (NFL, soccer…). */
    TEAMS,
    /** One person against another (tennis, MMA): each match or bout is its own game, under its event's name. */
    MATCHES,
    /** A whole field on one leaderboard (golf, racing). */
    FIELD,
}

@Serializable
enum class League(val sport: String, val slug: String, val short: String, val title: String, val kind: Kind, val icon: String, val query: String = "") {
    @SerialName("nfl") NFL("football", "nfl", "NFL", "NFL", Kind.TEAMS, "sports_football"),
    @SerialName("nba") NBA("basketball", "nba", "NBA", "NBA", Kind.TEAMS, "sports_basketball"),
    @SerialName("mlb") MLB("baseball", "mlb", "MLB", "MLB", Kind.TEAMS, "sports_baseball"),
    @SerialName("nhl") NHL("hockey", "nhl", "NHL", "NHL", Kind.TEAMS, "sports_hockey"),
    @SerialName("wnba") WNBA("basketball", "wnba", "WNBA", "WNBA", Kind.TEAMS, "sports_basketball"),
    // college scoreboards list only ranked teams unless asked for the whole division (groups) and enough of them (limit)
    @SerialName("cfb") CFB("football", "college-football", "CFB", "College Football", Kind.TEAMS, "sports_football", "groups=80&limit=300"),
    @SerialName("mcbb") MCBB("basketball", "mens-college-basketball", "NCAAM", "Men's College Basketball", Kind.TEAMS, "sports_basketball", "groups=50&limit=400"),
    @SerialName("wcbb") WCBB("basketball", "womens-college-basketball", "NCAAW", "Women's College Basketball", Kind.TEAMS, "sports_basketball", "groups=50&limit=400"),
    @SerialName("epl") EPL("soccer", "eng.1", "EPL", "Premier League", Kind.TEAMS, "sports_soccer"),
    @SerialName("mls") MLS("soccer", "usa.1", "MLS", "MLS", Kind.TEAMS, "sports_soccer"),
    @SerialName("laliga") LALIGA("soccer", "esp.1", "LaLiga", "LaLiga", Kind.TEAMS, "sports_soccer"),
    @SerialName("bundesliga") BUNDESLIGA("soccer", "ger.1", "Bundesliga", "Bundesliga", Kind.TEAMS, "sports_soccer"),
    @SerialName("seriea") SERIEA("soccer", "ita.1", "Serie A", "Serie A", Kind.TEAMS, "sports_soccer"),
    @SerialName("ucl") UCL("soccer", "uefa.champions", "UCL", "Champions League", Kind.TEAMS, "sports_soccer"),
    @SerialName("f1") F1("racing", "f1", "F1", "Formula 1", Kind.FIELD, "sports_motorsports"),
    @SerialName("pga") PGA("golf", "pga", "PGA", "PGA Tour", Kind.FIELD, "sports_golf"),
    @SerialName("atp") ATP("tennis", "atp", "ATP", "ATP Tennis", Kind.MATCHES, "sports_tennis"),
    @SerialName("wta") WTA("tennis", "wta", "WTA", "WTA Tennis", Kind.MATCHES, "sports_tennis"),
    @SerialName("ufc") UFC("mma", "ufc", "UFC", "UFC", Kind.MATCHES, "sports_mma"),
    ;

    /** Whether it has teams to follow (and team pages, rosters, standings). */
    val hasTeams get() = kind == Kind.TEAMS

    companion object {
        /** The league ESPN calls [sport]/[slug] (a search result names its league this way), if mi. Sports shows it. */
        fun of(sport: String?, slug: String?) = entries.firstOrNull { it.slug == slug && (sport == null || it.sport == sport) }
    }
}
