"use client";

import { Footer } from "@/components/footer";
import { Navbar } from "@/components/navbar";
import { useHighlight } from "@/hooks/useHighlight";
import { motion } from "framer-motion";
import { DeviceMockup } from "@/components/device-mockup";
import {
  ArrowDown, ArrowUp, Bell, CalendarDays, Download, Hand, Info, LayoutGrid, Navigation, Palette, Pin,
  Plus, RefreshCw, Search, Settings2, ShieldCheck, Star, Trophy, Upload, User, Users, Zap,
} from "lucide-react";

/** A guide section: its icon and title, then what's in it. */
function Section({ id, icon, title, children, image }: { id: string, icon: React.ReactNode, title: string, children: React.ReactNode, image?: string }) {
  const fadeInUp = { initial: { opacity: 0, y: 20 }, whileInView: { opacity: 1, y: 0 }, viewport: { once: true }, transition: { duration: 0.6 } };
  return (
    <motion.div id={id} {...fadeInUp} className="space-y-10 scroll-mt-28">
      <div className="flex items-center justify-center sm:justify-start gap-3">
        <div className="p-2 rounded-xl bg-primary-container text-on-primary-container">{icon}</div>
        <h2 className="text-2xl sm:text-3xl font-bold tracking-tight">{title}</h2>
      </div>
      <div className={image ? "grid lg:grid-cols-2 gap-12 items-center" : ""}>
        <div className="space-y-6">{children}</div>
        {image && <DeviceMockup src={image} color="orange" />}
      </div>
    </motion.div>
  );
}

function Para({ children, id }: { children: React.ReactNode, id?: string }) {
  return <p id={id} className="scroll-mt-28 text-base sm:text-lg text-on-surface-variant leading-relaxed font-medium">{children}</p>;
}

export default function UserDocs() {
  useHighlight();
  return (
    <main className="min-h-screen bg-surface-container-low text-on-surface transition-colors duration-300 overflow-x-hidden">
      <Navbar />
      <div className="pt-24 sm:pt-32 pb-20 px-6">
        <div className="max-w-4xl mx-auto">
          <div className="mb-16 text-center sm:text-left">
            <h1 className="text-4xl sm:text-6xl font-extrabold tracking-tighter mb-6">
              The Complete <span className="text-primary italic">User Guide</span>
            </h1>
            <p className="text-lg sm:text-xl text-on-surface-variant leading-relaxed font-medium">Every gesture, page and setting in mi. Sports.</p>
          </div>

          <section className="space-y-24 sm:space-y-32">
            <Section id="the-pill" icon={<Navigation size={24} />} title="The Pill">
              <Para>Everything starts from the bar at the bottom: the Pill in the middle, with a button at each side of the screen.</Para>
              <div className="grid gap-6">
                <GuideItem icon={<Plus size={20} />} title="Search & Follow (+)" desc="Search everything: teams, players and leagues, as you type. Before you type, the leagues to browse: follow a whole league, or open it to follow its teams." />
                <GuideItem icon={<CalendarDays size={20} />} title="Calendar" desc="The button left of the +, or swipe the Pill up: the calendar comes up from the bottom." />
                <GuideItem icon={<Star size={20} />} title="Following" desc="The star at the left edge, or swipe the Pill right: everything you follow." />
                <GuideItem icon={<Settings2 size={20} />} title="Settings" desc="The gear at the right edge, or swipe the Pill left." />
                <GuideItem icon={<Search size={20} />} title="Search" desc="Hold the Pill: it widens into a search field for teams, players and your games." />
                <GuideItem icon={<LayoutGrid size={20} />} title="The ⋮ menu" desc="Go to Today, the calendar, Following, Leagues & Standings, and quick switches for odds and refresh speed." />
              </div>
              <Para>New to mi. Sports? Settings › About › Gesture Walkthrough lets you try every swipe on a practice copy of the app, step by step. It shows by itself the first time you open the app.</Para>
            </Section>

            <Section id="timeline" icon={<Zap size={24} />} title="The Timeline" image="/images/home.jpg">
              <Para>The scores are one timeline of the games you follow, and nothing else. It opens at today, which sits on its own card in your accent colour, games or not.</Para>
              <div className="grid gap-6">
                <GuideItem icon={<ArrowUp size={20} />} title="Scroll up for the past" desc="Results go back as far as you scroll, up to three years; earlier months load as you near the top." />
                <GuideItem icon={<ArrowDown size={20} />} title="Scroll down for what's next" desc="Games to come, up to a year ahead." />
                <GuideItem icon={<Zap size={20} />} title="Live games stand out" desc="A game that's on is a size bigger, with a red LIVE badge, the clock in the left column and the leader's score in the accent colour." />
                <GuideItem icon={<Trophy size={20} />} title="By day, by league" desc="Each day is split by league. Your teams' and players' games come first. The day you're looking at heads the page, with Today to come back." />
                <GuideItem icon={<RefreshCw size={20} />} title="Always fresh" desc="While a game is on, scores refresh every 15, 30 or 60 seconds (Settings › Downloads › Refresh); the arrow beside the day refreshes now. Odds show under games to come." />
                <GuideItem icon={<RefreshCw size={20} />} title="Offline" desc="When ESPN can't be reached, what was loaded last stays on screen: the timeline's months, and any page you've opened before." />
              </div>
            </Section>

            <Section id="following" icon={<Star size={24} />} title="Following">
              <Para>mi. Sports shows only what you follow: teams, players and whole leagues. Follow with the star on a team&apos;s, player&apos;s or league&apos;s page, or a star in a list; unfollow the same way, or swipe it away on the Following page (with Undo).</Para>
              <div className="grid gap-6">
                <GuideItem icon={<Users size={20} />} title="Teams" desc="Their games, every one. Alerts and the live notification are for teams and players you follow." />
                <GuideItem icon={<User size={20} />} title="Players" desc="Their team's games, or for tennis, golf, racing and MMA, the matches they're in." />
                <GuideItem icon={<Trophy size={20} />} title="Leagues" desc="Every game in the league. With more than one league, chips at the top filter the timeline." />
              </div>
            </Section>

            <Section id="calendar" icon={<CalendarDays size={24} />} title="The Calendar" image="/images/calendar.jpg">
              <Para>Swipe the Pill up. Each day shows how many games you follow are on it; today is ringed, and a dot marks a live game. Swipe for other months, pick a day for its games, and search a day from the Pill. Tap Today to come back.</Para>
            </Section>

            <Section id="games" icon={<Zap size={24} />} title="Games">
              <Para>Tap a game for the score big at the top, both teams by full name, and its tabs: Summary, Box Score, Plays and Team Stats. Summary opens with the game drawn. While it&apos;s on, football shows a field with where the ball is, which way it&apos;s going and the line to gain, and baseball the diamond with the runners, count and outs. Hockey, basketball and soccer show every shot so far where it was taken (on the rink, the court or the pitch), each side&apos;s in its colour, during the game and after. Then comes the scoring by period (quarters, halves, periods, innings or sets; tennis by set) and, while it&apos;s on, the latest plays. Then come each side&apos;s leaders, the odds, win chance and where it&apos;s played. Box Score shows one side at a time (pick it above), and Team Stats puts each number on a bar in the two teams&apos; colours. Scroll up (anywhere on the page, the score included) and the big score folds into a slim bar at the top, its logos, scores and clock moving into place with your finger, so the stats get the screen; scroll back to the top, or tap the bar, to open it again. Pull down from there to refresh the game now. A baseball game that&apos;s on shows the current at-bat; a hockey game its three stars; a Formula 1 session its running order, and a finished race its full result. Tap a team&apos;s logo for its page, or a player in the box score for theirs.</Para>
            </Section>

            <Section id="teams" icon={<Users size={24} />} title="Teams" image="/images/team.jpg">
              <Para>A team&apos;s Details show the game on now or next, its form (W, L or T for the last five), its last game and its standing. Then: Games (coming up and results), Roster (with injuries and shirt numbers), Depth Chart (NFL), Standings (every team&apos;s logo, yours lit up), Stats and News.</Para>
            </Section>

            <Section id="players" icon={<User size={24} />} title="Players" image="/images/player.jpg">
              <Para>A player&apos;s page has their photo and team (scroll and it folds into a slim bar with their photo, name, pin and star, as a game&apos;s score does), this season&apos;s headline numbers, and their info as tiles (age, height, weight, birthplace, experience, college, draft). For NFL players: their depth chart spot, any injury, last week&apos;s fantasy points and this week&apos;s projection. Then their Game Log, Career and News. A tennis player&apos;s career goes season by season, with Show More for older seasons and for matches from more tournaments.</Para>
            </Section>

            <Section id="leagues" icon={<Trophy size={24} />} title="Leagues">
              <Para>Open a league from the + (or ⋮ › Leagues &amp; Standings, or Search All at the end of Following) to browse it without following: its Scores today, its Teams to follow one by one, and its Standings. Formula 1 has Drivers, Constructors and the season&apos;s Winners; golf, tennis and UFC show what&apos;s on now.</Para>
            </Section>

            <Section id="pin" icon={<Pin size={24} />} title="Pins and Alerts">
              <Para>On a game&apos;s page, Pin to Notifications puts its live score in an ongoing notification, drawn as a small scoreboard with both teams&apos; logos (open it for the names and what&apos;s happening), gone at full time; pin a game that&apos;s later on and it comes up shortly before the start. Unpin from the notification, or tap the button again: a pinned game&apos;s says Pinned (one pinned through its team, player or league, or Live Notification, too). To pin every game of a team, player or league, tap the pin beside the star on its page: each of its games then comes up in the live notification by itself as it starts.</Para>
              <Para>Final Scores and Game Starting only need notifications. The live notification and Big Moments also ask for Alarms &amp; reminders: Android lets a closed app bring up the live score at kickoff only from an exact alarm. Without it, the live score comes up once you open mi. Sports.</Para>
              <Para>In Settings › Alerts, for the teams and players you follow: Live Notification (their games pinned automatically), Big Moments (every score and lead change), Game Starting (15 minutes before) and Final Scores. Each is off until you turn it on.</Para>
              <Para id="delay">Watching on a stream that runs behind? Score Delay (Settings › Alerts) holds scores back in notifications by up to 10 minutes: Big Moments and Final Scores arrive that much later, and the live notification shows the score as it stood then (opened partway through a game, it says &quot;Score in 3 min&quot; until it catches up). Specific Delays lists every team, player and league you follow, so each can keep the global delay or have its own; when two teams you follow meet, the longer delay wins. The app itself always shows the real score.</Para>
            </Section>

            <Section id="tournaments" icon={<Trophy size={24} />} title="Tournaments">
              <Para>Every tournament has a page: tennis events, golf tournaments, races, fight cards, each league&apos;s postseason (the NFL playoffs and the Super Bowl, March Madness, the College Football Playoff and the bowls, the NBA, NHL and MLB playoffs) and the cups. Its bracket shows each draw&apos;s rounds side by side with every seed and result; its Teams or Players tab lists who&apos;s in it, seeded; its Games tab every game. Find one by searching its name (or another it goes by: &quot;Super Bowl&quot;, &quot;March Madness&quot;), from a league&apos;s Tournaments tab, or from any of its games.</Para>
              <Para>Lines join each matchup to the one its winner plays next, and the draw&apos;s and rounds&apos; names stay at the top while you scroll a long bracket. Search shows this season and last first; Show More brings every season before, as far back as the scores go (the NBA&apos;s to 1970, the NFL&apos;s to 2000). The coming season appears about a month before it starts.</Para>
            </Section>
            <Section id="widgets" icon={<LayoutGrid size={24} />} title="Widgets">
              <Para>Five widgets for your home screen: Following (the games you follow), Team, Player, League and Standings. The first four scroll through days of games, past results above and games to come below, and open at today. They wear the app's Theme, Accent Color and Pure Black; with Theme set to System they switch with your phone. Today's games sit on a tinted section, and the Today button in the heading brings you back to it. Tap a game to open it, the heading to open mi. Sports, or the refresh button to check now; hold a widget to move, resize or set it up. While a game is on, widgets refresh about every minute (every 5 with the screen off).</Para>
            </Section>

            <Section id="search" icon={<Search size={24} />} title="Search">
              <Para>Hold the Pill on the scores to find teams and players in every league, and your games by team name. On any other page the search Pill searches only that page: a game&apos;s leaders, box score, plays and team stats; a team&apos;s players, games, stats and news; a player&apos;s numbers and news; a league&apos;s teams and players; the teams, players and leagues you follow.</Para>
              <Para>The most popular teams and players come first, and tournaments show too. A thin bar runs at the top while results are still coming, and each section shows its first few with Show More for the rest (only then does it ask for more).</Para>
            </Section>

            {/* Settings reference */}
            <motion.div id="customization" className="space-y-12 scroll-mt-28">
              <div className="flex items-center justify-center sm:justify-start gap-3">
                <div className="p-2 rounded-xl bg-primary-container text-on-primary-container"><Settings2 size={24} /></div>
                <h2 className="text-2xl sm:text-3xl font-bold tracking-tight">Settings</h2>
              </div>
              <SettingsSection title="Scores" icon={<Zap size={16} />}>
                <SettingItem title="Odds" desc="Show the betting line on games still to come (and the full odds on a game's page)." />
              </SettingsSection>
              <SettingsSection title="Alerts" icon={<Bell size={16} />}>
                <SettingItem title="Live Notification" desc="Your teams' and players' games pinned to your notifications with the live score." />
                <SettingItem title="Big Moments" desc="Every score and lead change while they play." />
                <SettingItem title="Game Starting" desc="A heads-up 15 minutes before they play." />
                <SettingItem title="Final Scores" desc="The result when they finish." />
                <SettingItem title="Score Delay" desc="Hold scores back in notifications so they don't spoil a stream: Off, or 1 to 10 minutes." />
                <SettingItem title="Specific Delays" desc="Every team, player and league you follow, each with the global delay or one of its own. Swipe one to put it back on the global delay." />
              </SettingsSection>
              <SettingsSection title="Downloads" icon={<Download size={16} />}>
                <SettingItem title="Auto Refresh" desc="Scores update by themselves while you watch. Off: they're fetched once when shown, then when you pull down or tap refresh." />
                <SettingItem title="Refresh" desc="How often live scores update: 15s, 30s or 60s." />
                <SettingItem title="Logos & Photos" desc="Team logos and player photos as they show. Off: only the ones already kept, else initials." />
                <SettingItem title="Background Updates" desc="Keep widgets up to date, even while mi. Sports is closed." />
                <SettingItem title="Wi-Fi Only" desc="Background updates wait for Wi-Fi." />
                <SettingItem title="Tournament Lists" desc="Golf, racing, fight and tennis schedules, fetched once a day so search finds their tournaments. Off: tournaments are found from the games you've seen, and every postseason and cup." />
                <SettingItem title="Update Checks" desc="Look for a new version once a day. Off: About › Check for Updates still checks when you ask." />
              </SettingsSection>
              <SettingsSection title="Look & Feel" icon={<Palette size={16} />}>
                <SettingItem title="Theme" desc="Light, Dark or System." />
                <SettingItem title="Pure Black" desc="True black backgrounds in dark mode." />
                <SettingItem title="Accent Color" desc="Your wallpaper's colours (Android 12+), or one of mi.'s; basketball orange by default." />
                <SettingItem title="App Icon" desc="The home-screen icon dark (the trophy on near-black) or light (on near-white), picked from previews of both. Your launcher can take a moment to show it, and some put the icon back in the app drawer, to drag onto your home screen again." />
                <SettingItem title="Font Size" desc="The app's text size, 80% to 120%." />
                <SettingItem title="Font" desc="Standard, Rounded or the phone's own." />
                <SettingItem title="Pan Overflowed Text" desc="Text that doesn't fit slides to show the rest, in the places you choose." />
                <SettingItem title="Corners" desc="Square, Soft or Round." />
                <SettingItem title="List Spacing" desc="Compact, Normal or Airy." />
                <SettingItem title="List Style" desc="Cards or Table." />
                <SettingItem title="Status Bar" desc="Show or hide the phone's status bar." />
                <SettingItem title="Rotate Screen" desc="Turn mi. Sports sideways with your phone." />
                <SettingItem title="Gesture Haptics" desc="A tick when a swipe passes the point where it acts." />
              </SettingsSection>
              <SettingsSection title="Gestures" icon={<Hand size={16} />}>
                <SettingItem title="Long Press to Search" desc="Hold the Pill to search teams and players." />
                <SettingItem title="Pull to Refresh" desc="Pull down at the top of a game's page to refresh it now (it also refreshes by itself while it's on)." />
              </SettingsSection>
              <SettingsSection title="Backup & Reset" icon={<Upload size={16} />} id="your-data">
                <SettingItem title="Back Up" desc="Save what you follow and your settings to one file." />
                <SettingItem title="Restore" desc="Bring them back from a backup file; what you already follow stays." />
                <SettingItem title="Refresh Images" desc="Every logo and photo you've seen is kept on your phone (a few MB at most, 20 MB at the very most) so it loads at once; this fetches them all again, for a team's new logo." />
                <SettingItem title="Reset All Settings" desc="Back to defaults; what you follow is kept." />
                <SettingItem title="Wipe All Data" desc="Delete everything you follow, saved scores and settings." />
              </SettingsSection>
              <SettingsSection title="About" icon={<Info size={16} />}>
                <SettingItem title="Check for Updates" desc="mi. Sports checks GitHub for a new version, and shows What's New after updating." />
                <SettingItem title="Gesture Walkthrough" desc="Try every swipe again, step by step." />
                <SettingItem title="Report a Bug" desc="Opens a form on GitHub with your mi. Sports version filled in. Nothing is sent until you submit it there." />
                <SettingItem title="Suggest a Feature" desc="Opens a form on GitHub for your idea, with your version filled in." />
                <SettingItem title="More mi. Apps" desc="The other apps in the mi. family, in one row: tap it to see them all; tap one to open it, or its website if you don't have it." />
                <SettingItem title="Data Sources" desc="ESPN, the MLB Stats API, the NHL, OpenF1, Jolpica and Sleeper, and what each provides." />
                <SettingItem title="Credits" desc="The open-source projects mi. Sports is built with." />
              </SettingsSection>
            </motion.div>

            <Section id="privacy" icon={<ShieldCheck size={24} />} title="Privacy">
              <Para>No accounts, no ads, no tracking. What you follow stays on your phone; each connection sends only what it needs (a league, a day, a team or player). See the <a className="text-primary hover:underline" href="../privacy/">Privacy Policy</a>.</Para>
            </Section>
          </section>
        </div>
      </div>
      <Footer />
    </main>
  );
}

function GuideItem({ icon, title, desc }: { icon: React.ReactNode, title: string, desc: string }) {
  return (
    <div className="flex gap-4">
      <div className="shrink-0 w-10 h-10 rounded-xl bg-surface-container-high border border-outline-variant flex items-center justify-center text-on-surface-variant/80">
        {icon}
      </div>
      <div>
        <h4 className="font-bold text-lg leading-tight mb-1">{title}</h4>
        <p className="text-on-surface-variant font-medium leading-relaxed">{desc}</p>
      </div>
    </div>
  );
}

function SettingsSection({ title, icon, children, id: given }: { title: string, icon: React.ReactNode, children: React.ReactNode, id?: string }) {
  const id = given ?? title.toLowerCase().replace(/&/g, 'and').replace(/\s+/g, '-');
  return (
    <div id={id} className="space-y-6 scroll-mt-28">
      <div className="flex items-center gap-2 pb-2 border-b border-outline-variant">
        <div className="text-primary">{icon}</div>
        <h3 className="font-bold text-xl tracking-tight uppercase text-xs tracking-[0.2em] opacity-50">{title}</h3>
      </div>
      <div className="grid sm:grid-cols-2 gap-6">
        {children}
      </div>
    </div>
  );
}

function SettingItem({ title, desc, id: given }: { title: string, desc: string, id?: string }) {
  // its link (#setting-…) from its name
  const id = given ?? `setting-${title.toLowerCase().replace(/&/g, 'and').replace(/\s+/g, '-')}`;
  return (
    <div id={id} className="p-6 rounded-2xl bg-surface-container-high border border-outline-variant shadow-sm hover:border-primary/40 transition-colors scroll-mt-28">
      <h4 className="font-bold text-sm mb-2">{title}</h4>
      <p className="text-xs text-on-surface-variant leading-relaxed font-medium">{desc}</p>
    </div>
  );
}
