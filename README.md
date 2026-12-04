<p align="center"><img src="docs/public/icon.png" width="96" alt="mi. Sports icon: an orange trophy, and a dot beside its base" /></p>

<h1 align="center">mi. Sports</h1>

<p align="center">
  <strong>Live scores, odds, teams and players for the teams, players and leagues you follow. No accounts, no ads, no tracking.</strong>
</p>

<p align="center">
  <a href="https://github.com/mi-app-hub/mi-sports/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/mi-app-hub/mi-sports?sort=semver"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Material 3 Expressive" src="https://img.shields.io/badge/Material%203-Expressive-FF6A13">
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/License-MIT-green.svg"></a>
</p>

<p align="center">
  <img src="docs/public/images/home.jpg" width="240" alt="The games you follow on one timeline: yesterday's results above, today on its own card" />
  <img src="docs/public/images/calendar.jpg" width="240" alt="The calendar: how many games you follow on each day" />
  <img src="docs/public/images/player.jpg" width="240" alt="A player's page: their info, depth chart and fantasy points" />
</p>

**mi. Sports** is a scores app that shows you your games and nothing else. Follow teams, players or whole leagues
(60 leagues: the NFL, NBA, MLB, NHL, WNBA and more; minor league baseball from Triple-A to Rookie Ball, the winter,
independent and international leagues; college football,
basketball, baseball, hockey, volleyball and field
hockey; the Premier League and sixteen more soccer competitions; rugby, the AFL and lacrosse; Formula 1, IndyCar and
NASCAR; four golf tours; tennis, UFC and Bellator), and they come together on one timeline: today first,
past results above, games to come below, with whatever's on now standing out. A calendar marks every day you have
games. Open a game for its box score, plays, team stats, odds and win chance; a team for its form, schedule, roster,
depth chart, standings and news; a player for their info, season, game log and career; a tournament for its bracket. Pin a game to your
notifications to follow it live, and put what you follow on your home screen.

**[Website](https://mi-app-hub.github.io/mi-sports/)** · **[User Guide](https://mi-app-hub.github.io/mi-sports/user/)** · **[Releases](https://github.com/mi-app-hub/mi-sports/releases)**

## Highlights
- **Only what you follow**: teams, players and leagues; nothing else crowds the page. Browse any league from its page,
  its scores, teams and standings included, without following it.
- **One timeline**: opens at today; scroll up through past results, down through games to come, three years back and
  a year ahead, each day split by league. Games on now are bigger, with a red LIVE badge.
- **A calendar of your games**: swipe the Pill up, and every day with a game you follow shows how many.
- **One Pill**: + follows something, hold to search teams and players, swipe right for what you follow, left for
  Settings, up for the calendar.
- **Live**: scores refresh every 15, 30 or 60 seconds while a game is on, and stop when nothing is.
- **Search that knows who's famous**: the most popular teams and players first, tournaments too, a loading bar while
  it searches, and Show More for the rest.
- **Teams and players in depth**: form, next and last game, rosters and injuries, NFL depth charts, standings with
  logos, a player's info at a glance, their game log and career (a tennis player's season by season), and an NFL
  player's fantasy points.
- **More than ESPN where it counts**: a baseball game's at-bat, a hockey game's three stars, Formula 1's live running
  order, standings and every race result since 1950.
- **Tournaments**: every tennis event, golf tournament, race and fight card, every postseason (the NFL playoffs and
  Super Bowl, March Madness, the College Football Playoff and bowls, the NBA, NHL and MLB playoffs) and every cup, with
  its bracket (lines join the rounds, whose names stay at the top as you scroll), seeds, who's in it and its games.
  Search for one by name ("Wimbledon", "Super Bowl"): this season and last first, and Show More for every season
  before, some back to 1970.
- **Odds**: the line and total under games to come, the moneylines on the game's page. One switch hides them all.
- **Pin a game**: an ongoing notification with the live score, gone at full time (or pinned ahead, it comes up at the
  start). Optional alerts for big moments, games starting and final scores, and a Score Delay (for everything, or
  per team, player or league) so a stream that runs behind isn't spoiled.
- **Widgets**: Following, Team, Player and League scroll through days of games, past and to come, opening at today
  with today highlighted and a Today button to come back; plus Standings. They wear the app's theme and accent.
- **Works offline**: when ESPN can't be reached, what was loaded last stays on screen, the timeline and pages
  included.
- **You decide what it downloads**: Settings › Downloads has a switch for everything it fetches on its own: auto
  refresh, logos and photos, background updates, tournament lists and update checks.
- **Private**: no account, nothing about you leaves your phone, and backups are one file you keep.

## Install
Download `mi-sports-<version>-release.apk` from the [releases](https://github.com/mi-app-hub/mi-sports/releases) and open it. mi. Sports updates itself from GitHub releases.

## Build from source
```
git clone https://github.com/mi-app-hub/mi-sports
cd mi-sports
./gradlew :app:assembleDebug
```
Android Studio or the Android SDK with JDK 17+.

## More mi. Apps
- [mi. Browser](https://github.com/mi-app-hub/mi-browser): A simple, private browser built around one Pill
- [mi. Notes](https://github.com/mi-app-hub/mi-notes): Notes in folders on one calm page
- [mi. Budget](https://github.com/mi-app-hub/mi-budget): Your purchases, budgets and subscriptions, private on your phone
- [mi. Edits](https://github.com/mi-app-hub/mi-edits): A simple, private video and audio editor
- [mi. Weather](https://github.com/mi-app-hub/mi-weather): Every detail of the weather where you are, all inside the app

## License
MIT. Google Sans Flex is under the SIL Open Font License, Material Symbols under Apache 2.0. Scores and stats come from
ESPN's public site data, the MLB Stats API, the NHL's public API, OpenF1, Jolpica (the Ergast API's successor) and
Sleeper; mi. Sports isn't affiliated with any of them, or with any league or team.
