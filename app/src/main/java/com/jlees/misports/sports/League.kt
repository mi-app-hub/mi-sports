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
    // ---- football
    // (the CFL is left out: ESPN has its scores but no logos, standings, rosters or game pages)
    @SerialName("nfl") NFL("football", "nfl", "NFL", "NFL", Kind.TEAMS, "sports_football"),
    @SerialName("ufl") UFL("football", "ufl", "UFL", "UFL", Kind.TEAMS, "sports_football"),
    // college football and basketball scoreboards list only ranked teams unless asked for the whole division (groups) and
    // enough of them (limit); college baseball, hockey, volleyball and field hockey list every game without (one turns them empty)
    @SerialName("cfb") CFB("football", "college-football", "CFB", "College Football", Kind.TEAMS, "sports_football", "groups=80&limit=300"),

    // ---- basketball
    @SerialName("nba") NBA("basketball", "nba", "NBA", "NBA", Kind.TEAMS, "sports_basketball"),
    @SerialName("wnba") WNBA("basketball", "wnba", "WNBA", "WNBA", Kind.TEAMS, "sports_basketball"),
    @SerialName("gleague") GLEAGUE("basketball", "nba-development", "G League", "NBA G League", Kind.TEAMS, "sports_basketball"),
    @SerialName("fiba") FIBA("basketball", "fiba", "FIBA", "FIBA World Cup", Kind.TEAMS, "sports_basketball"),
    @SerialName("mcbb") MCBB("basketball", "mens-college-basketball", "NCAAM", "Men's College Basketball", Kind.TEAMS, "sports_basketball", "groups=50&limit=400"),
    @SerialName("wcbb") WCBB("basketball", "womens-college-basketball", "NCAAW", "Women's College Basketball", Kind.TEAMS, "sports_basketball", "groups=50&limit=400"),

    // ---- baseball
    @SerialName("mlb") MLB("baseball", "mlb", "MLB", "MLB", Kind.TEAMS, "sports_baseball"),
    @SerialName("cbase") CBASE("baseball", "college-baseball", "NCAABB", "College Baseball", Kind.TEAMS, "sports_baseball"),
    // the minor leagues: not ESPN's at all, but MLB's Stats API's (league/Milb.kt; their slugs only keep them apart)
    @SerialName("aaa") AAA("baseball", "milb-aaa", "AAA", "Triple-A", Kind.TEAMS, "sports_baseball"),
    @SerialName("aa") AA("baseball", "milb-aa", "AA", "Double-A", Kind.TEAMS, "sports_baseball"),
    @SerialName("higha") HIGH_A("baseball", "milb-higha", "High-A", "High-A", Kind.TEAMS, "sports_baseball"),
    @SerialName("singlea") SINGLE_A("baseball", "milb-a", "Single-A", "Single-A", Kind.TEAMS, "sports_baseball"),
    // the complex leagues (Arizona, Florida) and the Dominican Summer League
    @SerialName("rookie") ROOKIE("baseball", "milb-rookie", "Rookie", "Rookie Ball", Kind.TEAMS, "sports_baseball"),
    // the Arizona Fall League, the Caribbean's and Mexico's, Venezuela's and Australia's, October to February
    @SerialName("winter") WINTER("baseball", "milb-winter", "Winter", "Winter Leagues", Kind.TEAMS, "sports_baseball"),
    // the Atlantic League, American Association, Frontier and Pioneer Leagues, and the Mexican League
    @SerialName("indy") INDEPENDENT("baseball", "milb-indy", "Indy", "Independent Leagues", Kind.TEAMS, "sports_baseball"),
    // national teams: the World Baseball Classic and international tournaments
    @SerialName("intlbase") INTL_BASEBALL("baseball", "milb-intl", "Intl", "International Baseball", Kind.TEAMS, "sports_baseball"),

    // ---- hockey
    @SerialName("nhl") NHL("hockey", "nhl", "NHL", "NHL", Kind.TEAMS, "sports_hockey"),
    @SerialName("mchockey") MCHOCKEY("hockey", "mens-college-hockey", "NCAAH", "Men's College Hockey", Kind.TEAMS, "sports_hockey"),
    @SerialName("wchockey") WCHOCKEY("hockey", "womens-college-hockey", "NCAAWH", "Women's College Hockey", Kind.TEAMS, "sports_hockey"),

    // ---- soccer
    @SerialName("epl") EPL("soccer", "eng.1", "EPL", "Premier League", Kind.TEAMS, "sports_soccer"),
    @SerialName("laliga") LALIGA("soccer", "esp.1", "LaLiga", "LaLiga", Kind.TEAMS, "sports_soccer"),
    @SerialName("bundesliga") BUNDESLIGA("soccer", "ger.1", "Bundesliga", "Bundesliga", Kind.TEAMS, "sports_soccer"),
    @SerialName("seriea") SERIEA("soccer", "ita.1", "Serie A", "Serie A", Kind.TEAMS, "sports_soccer"),
    @SerialName("ligue1") LIGUE1("soccer", "fra.1", "Ligue 1", "Ligue 1", Kind.TEAMS, "sports_soccer"),
    @SerialName("eredivisie") EREDIVISIE("soccer", "ned.1", "Eredivisie", "Eredivisie", Kind.TEAMS, "sports_soccer"),
    @SerialName("primeira") PRIMEIRA("soccer", "por.1", "Primeira", "Primeira Liga", Kind.TEAMS, "sports_soccer"),
    @SerialName("championship") CHAMPIONSHIP("soccer", "eng.2", "EFL", "EFL Championship", Kind.TEAMS, "sports_soccer"),
    @SerialName("facup") FACUP("soccer", "eng.fa", "FA Cup", "FA Cup", Kind.TEAMS, "sports_soccer"),
    @SerialName("saudi") SAUDI("soccer", "ksa.1", "Saudi Pro", "Saudi Pro League", Kind.TEAMS, "sports_soccer"),
    @SerialName("ucl") UCL("soccer", "uefa.champions", "UCL", "Champions League", Kind.TEAMS, "sports_soccer"),
    @SerialName("uel") UEL("soccer", "uefa.europa", "UEL", "Europa League", Kind.TEAMS, "sports_soccer"),
    @SerialName("uecl") UECL("soccer", "uefa.europa.conf", "UECL", "Conference League", Kind.TEAMS, "sports_soccer"),
    @SerialName("mls") MLS("soccer", "usa.1", "MLS", "MLS", Kind.TEAMS, "sports_soccer"),
    @SerialName("ligamx") LIGAMX("soccer", "mex.1", "Liga MX", "Liga MX", Kind.TEAMS, "sports_soccer"),
    @SerialName("nwsl") NWSL("soccer", "usa.nwsl", "NWSL", "NWSL", Kind.TEAMS, "sports_soccer"),
    @SerialName("worldcup") WORLDCUP("soccer", "fifa.world", "World Cup", "FIFA World Cup", Kind.TEAMS, "sports_soccer"),

    // ---- rugby
    @SerialName("sixnations") SIXNATIONS("rugby", "180659", "Six Nations", "Six Nations", Kind.TEAMS, "sports_rugby"),
    @SerialName("premrugby") PREMRUGBY("rugby", "267979", "Prem", "Premiership Rugby", Kind.TEAMS, "sports_rugby"),
    @SerialName("rugbywc") RUGBYWC("rugby", "164205", "Rugby WC", "Rugby World Cup", Kind.TEAMS, "sports_rugby"),
    @SerialName("nrl") NRL("rugby-league", "3", "NRL", "NRL", Kind.TEAMS, "sports_rugby"),

    // ---- australian football
    @SerialName("afl") AFL("australian-football", "afl", "AFL", "AFL", Kind.TEAMS, "sports_rugby"),

    // ---- lacrosse
    // no lacrosse symbol in Material Symbols: the general one
    @SerialName("pll") PLL("lacrosse", "pll", "PLL", "Premier Lacrosse League", Kind.TEAMS, "sports"),
    @SerialName("nll") NLL("lacrosse", "nll", "NLL", "National Lacrosse League", Kind.TEAMS, "sports"),

    // ---- volleyball
    @SerialName("wcvb") WCVB("volleyball", "womens-college-volleyball", "NCAAWVB", "Women's College Volleyball", Kind.TEAMS, "sports_volleyball"),

    // ---- field hockey
    @SerialName("wcfh") WCFH("field-hockey", "womens-college-field-hockey", "NCAAFH", "Women's College Field Hockey", Kind.TEAMS, "sports_hockey"),

    // ---- motor racing
    @SerialName("f1") F1("racing", "f1", "F1", "Formula 1", Kind.FIELD, "sports_motorsports"),
    @SerialName("indycar") INDYCAR("racing", "irl", "IndyCar", "IndyCar", Kind.FIELD, "sports_motorsports"),
    @SerialName("nascar") NASCAR("racing", "nascar-premier", "NASCAR", "NASCAR Cup Series", Kind.FIELD, "sports_motorsports"),

    // ---- golf
    @SerialName("pga") PGA("golf", "pga", "PGA", "PGA Tour", Kind.FIELD, "sports_golf"),
    @SerialName("lpga") LPGA("golf", "lpga", "LPGA", "LPGA Tour", Kind.FIELD, "sports_golf"),
    @SerialName("dpworld") DPWORLD("golf", "eur", "DP World", "DP World Tour", Kind.FIELD, "sports_golf"),
    @SerialName("liv") LIV("golf", "liv", "LIV", "LIV Golf", Kind.FIELD, "sports_golf"),

    // ---- tennis
    @SerialName("atp") ATP("tennis", "atp", "ATP", "ATP Tour", Kind.MATCHES, "sports_tennis"),
    @SerialName("wta") WTA("tennis", "wta", "WTA", "WTA Tour", Kind.MATCHES, "sports_tennis"),

    // ---- mma
    @SerialName("ufc") UFC("mma", "ufc", "UFC", "UFC", Kind.MATCHES, "sports_mma"),
    @SerialName("bellator") BELLATOR("mma", "bellator", "Bellator", "Bellator", Kind.MATCHES, "sports_mma"),
    ;

    /** The Leagues page's heading for it: its sport (rugby union and league together). */
    val group: String get() = when (sport) {
        "football" -> "Football"; "basketball" -> "Basketball"; "baseball" -> "Baseball"; "hockey" -> "Hockey"
        "soccer" -> "Soccer"; "rugby", "rugby-league" -> "Rugby"; "australian-football" -> "Australian Football"
        "lacrosse" -> "Lacrosse"; "volleyball" -> "Volleyball"; "field-hockey" -> "Field Hockey"; "racing" -> "Motor Racing"
        "golf" -> "Golf"; "tennis" -> "Tennis"; "mma" -> "MMA"; else -> "More"
    }

    /**
     * Who plays in it, where the name doesn't say so and it'd be a guess otherwise: the women's leagues whose names
     * don't say "Women's", and the men's tour beside the women's one. Shown under the name on the Leagues page.
     */
    val gender: String? get() = when (this) {
        WNBA, NWSL, LPGA, WTA -> "Women's"
        ATP -> "Men's"
        FIBA -> "Men's & Women's"
        else -> null
    }

    /** A level of baseball in MLB's Stats API, where its data comes from instead of ESPN (league/Milb.kt). */
    val mlbSportId: Int? get() = when (this) {
        AAA -> 11; AA -> 12; HIGH_A -> 13; SINGLE_A -> 14; ROOKIE -> 16; WINTER -> 17; INDEPENDENT -> 23; INTL_BASEBALL -> 51; else -> null
    }

    /** Whether its whole season is one knockout competition (a cup), its games each in a round of it. */
    val cup: Boolean get() = this in setOf(FACUP, UCL, UEL, UECL, WORLDCUP, FIBA, RUGBYWC)

    /**
     * How widely followed it is, for ordering what search finds when nothing better tells them apart: 0 the biggest
     * leagues and tours, 1 the other professional ones, 2 college, development and the minor leagues.
     */
    val reach: Int get() = when (this) {
        NFL, NBA, MLB, NHL, EPL, LALIGA, UCL, MLS, WORLDCUP, F1, PGA, ATP, WTA, UFC, CFB, MCBB -> 0
        UFL, GLEAGUE, WCBB, CBASE, AAA, AA, HIGH_A, SINGLE_A, ROOKIE, WINTER, INDEPENDENT, MCHOCKEY, WCHOCKEY, WCVB, WCFH -> 2
        else -> 1
    }

    /** Whether it has teams to follow (and team pages, rosters, standings). */
    val hasTeams get() = kind == Kind.TEAMS

    companion object {
        /** Each sport's leagues together, in this order (the most watched first): the Leagues page's and the widget picker's groups. */
        val groups: List<Pair<String, List<League>>> by lazy { entries.groupBy { it.group }.toList() }

        /** The league ESPN calls [sport]/[slug] (a search result names its league this way), if mi. Sports shows it. */
        fun of(sport: String?, slug: String?) = entries.firstOrNull { it.slug == slug && (sport == null || it.sport == sport) }
    }
}
