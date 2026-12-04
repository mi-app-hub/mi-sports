# mi. Sports: code standard

Kotlin, Jetpack Compose (Material 3 Expressive). Code is in `app/src/main/java/com/jlees/misports/`. It follows the
mi. brand standard (the `mi-brand` skill); the shared kit in `ui/common/`, `ui/OverlaySheet.kt`, `ui/Dialogs.kt`
(`ModalFrame`), `ui/settings/SettingsKit.kt`, `SettingsParts.kt`, `SettingsView.kt`, `data/Store.kt` and `update/` is
copied from mi-notes (via `scaffold/new_app.py`) until it moves to a shared `mi-design` library. Fix kit files here and
note it in the commit; they're copied to the other apps when those are worked on.

## 1. A feature is one package

| Package | Owns |
|---|---|
| `sports/` | the models (`League`, `Models.kt`: Team, Player, Game, Side, Scoreboard and the page types), reading ESPN (`EspnParse`, pure) and its addresses with the one HTTP helper (`Espn.kt`), a game's page (`EspnGame`, pure: summary, shots), periods (`PeriodRules`: names, line scores), the rules (`ScoresRules`, pure: `Follows` and what it shows, ordering, the calendar's marks, the live notification's `watch`, alerts), the stores (`FollowStore` for teams, players and leagues; `ScoresStore` for days, plus months and schedules in memory; `SportsData`: one copy per process for the app, the background check, the live notification and widgets), and logos (`Logos`) |
| `catalog/` | the foundation every page, widget, alert and the timeline get data through: `Catalog` (the one front door), `Source` (each data source behind one interface: `EspnSource`, `MlbStatsSource`; a new source implements it and joins `Sources.all`), `Entities` (`EntityStore`: one record per team, player and tournament by league and id, merged from every answer, a roster replacing a team's player list, searched at once before any source answers; `cache/entities/`, bounded, written only when a record gains something or is seen again a day on), `Tournaments` (a tournament's draws, rounds and matchups built from its games, pure) |
| `league/` | other keyless sources, each used where it beats ESPN or ESPN has nothing: MLB Stats API (the minor leagues whole: `Milb.kt`, behind `MlbStatsSource`, which Catalog asks for every `League.mlbSportId` league; and the live at-bat for MLB and the minors), NHL (three stars, shots), OpenF1 (live running order), Jolpica (F1 standings, winners, race results), Sleeper (NFL depth charts, injuries, fantasy; its 15 MB player list streamed once a day into a trimmed cache file). NBA's own live data refuses non-browser clients: not used |
| `home/` | the scores (HomeScreen: followed games only, one timeline opening at today (today's rows on one rounded accent card with a soft shadow, games or not: `todayBand`), each day split by league, months added as you scroll past either end; chips; a refresh button in the header), CalendarView (mi. Budget's calendar, up from the bottom), GameCard (SofaScore's match row; live games with a red LIVE badge in the list's own row, and a size up on the timeline), HomePill (the main bar) |
| `pages/` | the pages sheet: Following (ending in Search All), Search (the +, Search All: the leagues to browse, and a search of every team, player and league, the keyboard up at once), Leagues (⋮ › Leagues & Standings), a league (F1: Jolpica's standings and winners), a team (Details with form, Games, Roster, NFL Depth Chart, Standings, Stats, News), a player (its profile folding into a slim bar as the stats scroll, as a game's score does: `Collapse.kt`; Player Info tiles, Sleeper's NFL section, Game Log, Career, News), a game (its big score folding into a slim bar as the stats scroll: the nested scroll in `GamePage.kt`, the header's piece-by-piece fold in `GameHeader.kt`; the game drawn first, in `LiveViews.kt`: while it's on, football's field or baseball's diamond; during and after it, every shot on hockey's rink, basketball's court or soccer's pitch; then the scoring by period for every sport with trustworthy periods (`PeriodRules.kt`'s `lineScore`: not rugby union, whose are running totals; tennis by sets), then the latest plays; a finished game leaves out tabs ESPN never filled; leaders by side; a box score per side; team stats as bars in the teams' colours); a star to follow on each profile; each page's search searches only that page (`PageSearch.kt`); shared parts (`PageList`, `rememberLoad`, tabs, stat tables with logos, win-chance chart) |
| `live/` | notifications (`Notify`, the permission ask), the background check and alarms (`Alerts`, `CheckJob`, `AlarmReceiver`, `BootReceiver`), the live notification (`LiveService`; drawn as a scoreboard with both logos in `layout/notification_live*.xml`), Score Delay (`DelayedAlerts`: alerts held back in `pending_alerts.json` and posted by an alarm, the live loop, the background check or a restart, dropped when switched off or no longer followed, and when long overdue (a Big Moment after 30 minutes, a final score after a day); the live notification shows each game as it stood that many minutes ago, `delayedLook`, and looks every minute while what it shows is still on, `liveCheckMs`; the delay per game is `scoreDelayFor` in `ScoresRules`: the longest of its followed teams' and players' own, else its league's, else the global; set in Settings › Alerts, the specific ones on a sub-page, `DelaySettings.kt`). Alarms & reminders is asked for only by alerts that start the live score (Live Notification, Big Moments, a pin). Android 12+ won't let the background check start the live notification itself: it sets the start alarm for now instead, or starts it again directly if it's already running (Android allows that, and it then watches your teams' games too), never alarming now while it runs, since that alarm runs the check again; games unpinned from the notification are left out (`liveStart`) |
| `widgets/` | Following (class `MyTeamsWidget`), Team, Player and League: lists that scroll through days of games, past and to come, today's rows on a tinted, rounded section (`todayPart`, today always listed) and only the last 3 days with games before it, starting on Today (its heading at the top; a Today pill in the heading goes back) when placed, set up, on a new day, or at a redraw after 10 quiet minutes (scrolled after the draw and again when the list loads its rows: `Widgets.toToday`, `anchorRow`; then the drawing is sent whole again, since Android replays kept scrolls whenever the launcher rebuilds a widget, so holding one is left to the launcher) (`WidgetRules`, pure: the timeline, `widgetReanchors`, when a saved day is stale, `widgetRecheck`; `WidgetData`: what each fetches; `WidgetListService`: the rows); Standings (rows added in code); `WidgetTheme`: the app's own scheme (`ui/Theme.kt`'s `colorScheme`) by Theme, accent and Pure Black, light and dark sets on Android 12+ for System, redrawn when they change; previews in the picker (`layout/widget_preview_*`, Android 12+); WidgetSetup |
| `onboarding/` | the gesture walkthrough, as mi. Notes' and mi. Browser's: a hands-on tour over a practice copy of the app (`GuideParts.kt`: the scores with the main bar, what you follow, the calendar and Settings coming in from their sides, a game page), the part to try lit, a fingertip acting it out, a caption ticking each gesture off; nothing real touched. Shown once, replayable from About; it skips what Settings › Gestures has turned off |
| `update/` | GitHub release checks and installs, What's New |
| `launcher/` | the home-screen icon's look (`AppIcon.kt`: the two launcher entries, `LaunchActivity`, the Follow a Team shortcut) |

Shell packages: `data/` (Settings, JsonStore/Saver, Backup), `logic/` (accent colours, the GitHub feedback forms' addresses), `ui/` (App, Theme, OverlaySheet,
Dialogs, `ui/settings/` one file per section, `ui/common/` the kit).

## 2. Saved formats are contracts
- `follows.json` (List<Team>), `follow_players.json` (List<Player>), `follow_leagues.json` (List<League>), `pins.json` (Follows: the teams, players and leagues whose every game is pinned), `scores.json`
  (scoreboards of the days around today), `settings.json`, `widgets.json`, `alerted.json`, `later_pins.json`, `unpinned.json` (games unpinned from the live notification, kept a day), `pending_alerts.json` (alerts Score Delay holds back), and the
  backup's `data.json` (`{settings, follows, players, leagues, pins}`: `follows` keeps its name, so 0.1.0 backups read). Change them only by adding fields with defaults;
  `League` and other enums keep their `@SerialName`s.
- Leagues: 60: 52 from ESPN, and from MLB's Stats API the baseball ESPN lacks: Triple-A, Double-A, High-A, Single-A, Rookie Ball, the winter leagues, the independent leagues and international play (`League.kt`, each with a fixed `@SerialName`), listed in groups on the Leagues page (`League.groups`, by sport; used by the widget picker too; a test checks each sport's leagues sit together). The CFL is left out (ESPN has its scores but no logos, standings, rosters or game pages). College baseball and volleyball build months from team schedules (`monthFromSchedules`): a busy month passes ESPN's 1,000-game cap. A team schedule ESPN fails to serve (rugby's) comes from the league's year scoreboards (`Espn.schedule`). Months are fetched one at a time and read as they arrive (an NBA month is ~5 MB).
- Tournaments: a tennis event, golf tournament, race weekend or fight card (by its event id), a league's postseason (`post-<season>`: by week for the NFL, by month for the NBA, NHL, MLB and others, in one ask for college) or a cup's season (`season-<year>`), from `EspnTournaments` and `Milb`; every season back to the first its source has (`Seasons`: since, skips, every four years for World Cups), the coming one listed only a month before it opens, events a month ahead; rounds and draws from the season's slug where it names one (cups, MLS, NWSL, college baseball) else ESPN's notes (`placeFromNote`); brackets laid out feeder by feeder (`inBracketOrder`), each draw's and round's names pinned while its bracket scrolls. Every league's list is learned at launch so search finds them (postseasons and cups need no ask; golf, racing and fights one small calendar a day; tennis the current scoreboard, a few KB, every 6 hours: ESPN's year of tennis is 20 MB and more; and every event any game shown belongs to, learned as it's seen: `Catalog.games`); a game's page links its tournament. While a game of it is on, a tournament asked for again re-asks only today's scoreboard (`Catalog.tournament`); anything over (a past month, week, event or season: `Saved.settled`) is read from disk for a month, not asked for again.
- Show More: wherever there's more than most people want, the rest waits behind a Show More (`ShowMore`), and what costs an ask is asked for only then: search shows a competition's latest two seasons and the first 8 teams and players (`Catalog.sections`; the sources asked again for 25 on Show More; a league page's search asks only its own source), a tennis career its latest 5 seasons (10 more each time), a tennis game log 5 tournaments, a game's plays 300.
- Navigation: everything named opens its page. A side (`openSide`: a team's page, or for tennis, golf, racing and MMA the player's; a doubles pair has none), a player anywhere (rosters, box scores, leaders, leaderboards, search), a game anywhere (cards, a player's game log rows), a league (the timeline's league names, a game's and team's League row). The pages sheet keeps each page in the stack as it was left (`PagesView`: a `SaveableStateHolder` keyed by level, so a page's scroll, tab and folded header come back; its search text in the pure `PageStack` (`Pages.kt`, with the `Page` types), tested in `NavigationTest`; a game page with no list behind it titles itself through `gameTitles`), and `rememberLoad` shows what it fetched lately at once while it fetches again, keyed by its key alone: each call's key names what it fetches ("NBA:13:roster"), since R8 merges look-alike lambdas in release builds and a shared key once handed a team page the wrong answer (`LoadKeysTest` checks it).
- Photos: an answer without one (ESPN's tennis and golf profiles) uses ESPN's usual place for it (`headshotUrl`).
- Tennis players: ESPN's site API has no career or game log for them, so both come from its core API (`sports.core.api.espn.com`): the singles record (`parseTennisCareer`), and their matches from their last five tournaments (the event log names them; each tournament's whole draw is one day's scoreboard: `Espn.tennisMatches`).
- An answer of "not found" (HTTP 4xx, `HttpStatus.missing`) shows "Nothing to Show", not "Couldn't Reach ESPN": `Load.Missing`.
- Caches (not contracts, safe to delete; every one bounded, trimmed by `SportsData.trimCaches` at launch and in the background check, so widget-only use is trimmed too): `cache/answers/` (`Saved`: the last good answer of every page's request, ESPN's pages and summaries, Jolpica, Sleeper's weeks, gzipped, 10 MB; shown when a fetch fails, so nothing goes blank offline; never live scoreboards, which `scores.json` keeps), `cache/months/` (the timeline's months of followed games, shown at launch while they're fetched again; only the 7 around now are kept), `cache/logos/` (every image shown, as WebP at 64, 128 or 256 px, least recently used going first past 20 MB on disk; a photo ESPN doesn't have is remembered for a day as a `.none` marker; Settings › Backup & Reset › Refresh Images clears it all), `cache/sleeper_nfl.json` (Sleeper's
  player list trimmed to what's used, refetched daily), team schedules and pages' answers in memory too (pages' kept 2 minutes, never live scores).
- Other sources' answers aren't ours: they're read leniently (a missing field is a blank) and tested against real,
  trimmed answers in `app/src/test/resources/` (`espn/`, `jolpica/`, `sleeper/`). When one changes shape, refresh the
  fixture and fix its parser.

## 3. Followed by default
Nothing shows unless it's followed: the scores, the calendar's marks and the Following widget show only games
`Follows.shows` covers (followed teams, players, whole leagues). Browsing everything is on purpose, from a league's page
(Scores, Teams, Standings) or search. Alerts and the live notification use `Follows.mine` (teams and players only).

## 4. State lives in a store; decisions are pure functions
- `FollowStore` and `ScoresStore` own their state (Compose state, named methods, debounced `Saver`s). Network calls run
  on `Dispatchers.IO`; their results are put into the store on the main thread in the app.
- `SportsViewModel` holds the UI state (today, the timeline's months, chip, sheet, pages, dialog), keeps the live days'
  scores fresh while visible (`refreshSeconds` decides how often; months refresh hourly, past ones daily), and
  coordinates (Undo, pinning).
- `ScoresRules`, `EspnParse` and the `league/` parsers are pure with JVM tests (`ScoresRulesTest`, `EspnParseTest`,
  `LeagueSourcesTest`, `StoresTest`, `BackupTest`). A test for a bug must fail with the bug put back. Run
  `./gradlew :app:testDebugUnitTest` before calling anything done.

## 5. Settings
One file per section in `ui/settings/` (`ScoresSettings.kt` holds Scores and Alerts; `DelaySettings.kt` Score Delay; `DownloadsSettings.kt` Downloads; a row can open a sub-page of its own through `LocalSettingsNav`), listed
in `SettingsView` under the headings Sports, Appearance, Navigation, General. Nothing is downloaded without being asked
unless a Settings › Downloads switch allows it (the user's rule): Auto Refresh (the home's refresh loop and pages'
`every`), Logos & Photos (`Logos.load`), Background Updates (the background check and the widgets redrawn on leaving),
Wi-Fi Only, Tournament Lists (`learnTournaments` at launch), Update Checks. Work without the app's screens reads the
switches from `data/Downloads.kt`, kept in step with the settings. A new automatic download gets its own switch there. New fields go in `data/Settings.kt` with a default; defaults change
only through `Settings.migrated()`, with a test.

## 6. Privacy
Connections: ESPN (site data and images), MLB Stats API, NHL API, OpenF1, Jolpica, Sleeper, GitHub (updates). Each sends only a league, a
day or month, or a team, player or game id; no accounts, cookies or device ids. Background work is a JobScheduler
check only while it has a use (every 15 minutes with an alert on, hourly for widgets, and a one-off check a minute later while a game a widget shows is on (5 with the screen off), or at its next game's start: `widgetRecheck`; the app redraws widgets once on leaving, not on each refresh) and alarms for your next game; the
live notification's foreground service runs only while a game is on or about to start (`watch`), and stops when Android
15's time limit says so (`onTimeout`). Keep PRIVACY.md, the manifest comment and Settings › About › Data Sources true when a connection changes.

## Project rules
- The in-app logo is drawn in the text colour; the app's basketball orange (`#FF6A13`) is the launcher icon's and the
  default accent. The icon is a trophy; the dot is your team's turn to lift it. Look & Feel › App Icon offers it dark
  (near-black, the default) or light (`#F5F5F7`), as mi-brand §2 "Light or dark": two launcher entries in the manifest
  (activity-aliases `AppIconDark` and `AppIconLight`, one enabled at a time by `launcher/AppIcon.kt`), both opening
  `LaunchActivity`, which hands on to MainActivity in a task of its own (Android closes the task an entry opened when
  that entry is turned off); it wears `Theme.NoDisplay`, never a visible theme, or the app seems to open twice. Changes
  on the launch path (manifest themes, the entries, tasks, the splash) are checked with a cold-start screenshot sequence
  and on a phone before a release: the emulator draws too few frames to show them. `ic_launcher_foreground_light.xml` is `ic_launcher_foreground.xml` with its cut-outs in the
  near-white, so change the two together, and re-render `docs/public/icon.png` (the browser's scale: translate 19,
  scale 0.7) when the icon changes.
- Layout of lists, team and player pages follows SofaScore and the usual sports apps (the user's decision), in mi.'s
  colours, type and components: match rows with the time on the left, league headers, form chips, info tiles.
- Settings › About › More mi. Apps (one row in Help & Feedback that opens to show them, decided by the user) lists
  every other mi. app in mi-brand's family table, released or not, with its launcher icon
  (`drawable/ic_family_<slug>.xml`, copied from each app); a tap opens the app if installed (packages in
  the manifest's `<queries>`), else `https://mi-app-hub.github.io/mi-<slug>/`. The README and the docs homepage list the
  same apps (the docs cards' icons are copies of each app's `docs/public/icon.png` at 192px in `docs/public/apps/`). Add an
  app to all three when it joins the family table, and refresh the icon copies (`ic_family_<slug>.xml` and the docs
  ones) whenever another app's icon changes.
- Versioning: MAJOR massive, MINOR significant features, PATCH fixes/QoL. The APK is `mi-sports-<version>-release.apk`.
- Test on the `mi_sports_test` emulator (port 5620, `ANDROID_SERIAL=emulator-5620`) only when needed, and shut it down
  afterwards; never the user's phone.
- Commit or push only when asked. Never commit `keystore.properties` or `*.jks`.
