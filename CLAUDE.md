# mi. Sports: code standard

Kotlin, Jetpack Compose (Material 3 Expressive). Code is in `app/src/main/java/com/jlees/misports/`. It follows the
mi. brand standard (the `mi-brand` skill); the shared kit in `ui/common/`, `ui/OverlaySheet.kt`, `ui/Dialogs.kt`
(`ModalFrame`), `ui/settings/SettingsKit.kt`, `SettingsParts.kt`, `SettingsView.kt`, `data/Store.kt` and `update/` is
copied from mi-notes (via `scaffold/new_app.py`) until it moves to a shared `mi-design` library. Fix kit files here and
note it in the commit; they're copied to the other apps when those are worked on.

## 1. A feature is one package

| Package | Owns |
|---|---|
| `sports/` | the models (`League`, `Models.kt`: Team, Player, Game, Side, Scoreboard and the page types), reading ESPN (`EspnParse`, pure) and its addresses with the one HTTP helper (`Espn.kt`), the rules (`ScoresRules`, pure: `Follows` and what it shows, ordering, the calendar's marks, the live notification's `watch`, alerts), the stores (`FollowStore` for teams, players and leagues; `ScoresStore` for days, plus months and schedules in memory; `SportsData`: one copy per process for the app, the background check, the live notification and widgets), and logos (`Logos`) |
| `league/` | other keyless sources, each used where it beats ESPN: MLB Stats API (at-bat), NHL (three stars, shots), OpenF1 (live running order), Jolpica (F1 standings, winners, race results), Sleeper (NFL depth charts, injuries, fantasy; its 15 MB player list streamed once a day into a trimmed cache file). NBA's own live data refuses non-browser clients: not used |
| `home/` | the scores (HomeScreen: followed games only, one timeline opening at today, each day split by league, months added as you scroll past either end; chips; pull to refresh), CalendarView (mi. Budget's calendar, up from the bottom), GameCard (SofaScore's match row; live games tinted with a LIVE badge, and a size up on the timeline), HomePill (the main bar) |
| `pages/` | the pages sheet: Following, Leagues, a league (F1: Jolpica's standings and winners), a team (Details with form, Games, Roster, NFL Depth Chart, Standings, Stats, News), a player (Player Info tiles, Sleeper's NFL section, Game Log, Career, News), a game; each with Follow where it applies; shared parts (`PageList`, `rememberLoad`, tabs, stat tables with logos, win-chance chart) |
| `live/` | notifications (`Notify`, the permission ask), the background check and alarms (`Alerts`, `CheckJob`, `AlarmReceiver`, `BootReceiver`), the live notification (`LiveService`) |
| `widgets/` | Following (class `MyTeamsWidget`), One Team, League Scoreboard and Standings widgets (RemoteViews), WidgetSetup |
| `onboarding/` | the gesture walkthrough (a checklist over the real app) |
| `update/` | GitHub release checks and installs, What's New |

Shell packages: `data/` (Settings, JsonStore/Saver, Backup), `logic/` (accent colours), `ui/` (App, Theme, OverlaySheet,
Dialogs, `ui/settings/` one file per section, `ui/common/` the kit).

## 2. Saved formats are contracts
- `follows.json` (List<Team>), `follow_players.json` (List<Player>), `follow_leagues.json` (List<League>), `scores.json`
  (scoreboards of the days around today), `settings.json`, `widgets.json`, `alerted.json`, `later_pins.json`, and the
  backup's `data.json` (`{settings, follows, players, leagues}`: `follows` keeps its name, so 0.1.0 backups read). Change them only by adding fields with defaults;
  `League` and other enums keep their `@SerialName`s.
- Caches (not contracts, safe to delete): `cache/logos/` (capped at 800 files), `cache/sleeper_nfl.json` (Sleeper's
  player list trimmed to what's used, refetched daily), the calendar's months and team schedules (memory only).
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
One file per section in `ui/settings/` (`ScoresSettings.kt` holds Scores and Alerts), listed in `SettingsView` under the
headings Sports, Appearance, Navigation, General. New fields go in `data/Settings.kt` with a default; defaults change
only through `Settings.migrated()`, with a test.

## 6. Privacy
Connections: ESPN (site data and images), MLB Stats API, NHL API, OpenF1, Jolpica, Sleeper, GitHub (updates). Each sends only a league, a
day or month, or a team, player or game id; no accounts, cookies or device ids. Background work is a JobScheduler
check only while it has a use (every 15 minutes with an alert on, hourly for widgets) and alarms for your next game; the
live notification's foreground service runs only while a game is on or about to start (`watch`), and stops when Android
15's time limit says so (`onTimeout`). Keep PRIVACY.md, the manifest comment and Settings › About › Data Sources true when a connection changes.

## Project rules
- The in-app logo is drawn in the text colour; the app's basketball orange (`#FF6A13`) is the launcher icon's and the
  default accent. The icon is a trophy; the dot is your team's turn to lift it.
- Layout of lists, team and player pages follows SofaScore and the usual sports apps (the user's decision), in mi.'s
  colours, type and components: match rows with the time on the left, league headers, form chips, info tiles.
- Settings › About › More mi. Apps lists every other mi. app in mi-brand's family table, released or not, with its
  launcher icon (`drawable/ic_family_<slug>.xml`, copied from each app); a tap opens the app if installed (packages in
  the manifest's `<queries>`), else `https://mi-app-hub.github.io/mi-<slug>/`. The README and the docs homepage list the
  same apps. Add an app to all three when it joins the family table.
- Versioning: MAJOR massive, MINOR significant features, PATCH fixes/QoL. The APK is `mi-sports-<version>-release.apk`.
- Test on the `mi_sports_test` emulator (port 5620, `ANDROID_SERIAL=emulator-5620`) only when needed, and shut it down
  afterwards; never the user's phone.
- Commit or push only when asked. Never commit `keystore.properties` or `*.jks`.
