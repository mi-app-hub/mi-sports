"use client";

import { Navbar } from "@/components/navbar";
import { Footer } from "@/components/footer";

const UPDATED = "November 26, 2026";

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section className="space-y-3">
      <h2 className="text-xl sm:text-2xl font-bold tracking-tight">{title}</h2>
      <div className="space-y-3 text-base leading-relaxed text-on-surface-variant">{children}</div>
    </section>
  );
}

export default function Privacy() {
  return (
    <main className="min-h-screen bg-surface-container-low text-on-surface transition-colors duration-300 overflow-x-hidden">
      <Navbar />
      <div className="pt-24 sm:pt-32 pb-20 px-6">
        <article className="max-w-3xl mx-auto space-y-12">
          <header className="space-y-4">
            <h1 className="text-4xl sm:text-6xl font-extrabold tracking-tighter">
              Privacy <span className="text-primary italic">Policy</span>
            </h1>
            <p className="text-sm text-on-surface-variant font-medium">Last updated {UPDATED}</p>
            <p className="text-lg leading-relaxed text-on-surface-variant">
              mi. Sports collects no personal data. There are no accounts, no analytics, no ads and no crash reporters.
              What you follow stays on your device.
            </p>
          </header>

          <Section title="What stays on your device">
            <p>
              The teams, players and leagues you follow, your settings, and the scores last fetched (kept a few days so
              they show at once), and any alert Score Delay is holding back, until it&apos;s due. They are stored in the app&apos;s private storage on your phone and nowhere else, and
              leave it only when you export a backup. You can delete them at any time with Settings → Backup &amp; Reset →
              Wipe All Data, or by uninstalling mi. Sports.
            </p>
            <p>
              Team logos, player photos, Sleeper&apos;s list of NFL players and the teams, players and tournaments the
              app has seen (so search finds them at once) are kept in the app&apos;s cache, which Android can clear at any time.
            </p>
          </Section>

          <Section title="Connections mi. makes">
            <p>
              Each is made straight from your phone and sends only what it needs: a league, a day or month, or a team,
              player or game. No account, no cookies, no device identifiers.
            </p>
            <ul className="list-disc pl-6 space-y-2">
              <li><strong>ESPN</strong> (site.api.espn.com, site.web.api.espn.com, a.espncdn.com): scores, odds, standings, teams, rosters, players, news and search, tournaments and their games, and team logos and player photos. What you type in search is sent to ESPN to find teams and players.</li>
              <li><strong>MLB Stats API</strong> (statsapi.mlb.com): minor league, winter, independent and international baseball (scores, schedules, teams, standings, rosters, players and their stats), and the current at-bat when you open a baseball game that&apos;s on.</li>
              <li><strong>NHL</strong> (api-web.nhle.com): the three stars and shots when you open a hockey game.</li>
              <li><strong>OpenF1</strong> (api.openf1.org): the running order when you open a Formula 1 session that&apos;s on, or a practice or qualifying result.</li>
              <li><strong>Jolpica</strong> (api.jolpi.ca): Formula 1 standings, the season&apos;s winners, and a finished race&apos;s result, when you open them.</li>
              <li><strong>Sleeper</strong> (api.sleeper.app): when you open an NFL team&apos;s depth chart or an NFL player, the list of NFL players (at most once a day, kept in the app&apos;s cache) and that week&apos;s fantasy numbers.</li>
              <li><strong>GitHub</strong> (api.github.com): checking for a newer version of mi. Sports (at most every 12 hours unless Settings → Downloads → Update Checks is off, and when you tap Check for Updates), downloading it if you choose Install, and that version&apos;s release notes for What&apos;s New.</li>
            </ul>
            <p>
              While mi. Sports is closed it checks the games you follow only when something needs it: about every 15
              minutes with an alert turned on, hourly for widgets on your home screen, and about once a minute while a game
              they show is on (every 5 minutes with the screen off; Settings → Downloads → Background Updates, optionally on Wi-Fi only). A pinned game&apos;s live notification checks about once a minute, only
              while that game is on or about to start.
            </p>
            <p>
              Everything mi. Sports fetches on its own can be turned off in Settings → Downloads: Auto Refresh, Logos
              &amp; Photos, Background Updates, Tournament Lists and Update Checks.
            </p>
            <p>
              Each of these services receives your IP address and basic device information, as with any web request,
              under its own privacy policy.
            </p>
          </Section>

          <Section title="Permissions">
            <ul className="list-disc pl-6 space-y-2">
              <li><strong>Internet</strong>: for the connections above.</li>
              <li><strong>Notifications</strong>: asked the first time you turn on an alert or pin a game.</li>
              <li><strong>Alarms &amp; reminders</strong>: offered when you turn on an alert, so a game&apos;s alert comes on the minute.</li>
              <li><strong>Run in the foreground</strong>: only while a pinned game&apos;s live notification is up.</li>
              <li><strong>Run at startup</strong>: to set the background check and alarms again after a restart.</li>
              <li><strong>Install apps</strong>: asked by Android the first time you install an update from inside mi. Sports.</li>
            </ul>
          </Section>

          <Section title="Children">
            <p>mi. Sports collects nothing from anyone, children included.</p>
          </Section>

          <Section title="Changes and contact">
            <p>
              If this policy changes, the new version will be posted on this page with a new date. Questions? Open an
              issue on <a className="text-primary hover:underline" href="https://github.com/mi-app-hub/mi-sports/issues" target="_blank" rel="noopener noreferrer">GitHub</a>.
            </p>
            <p>mi. Sports is not affiliated with or endorsed by ESPN, MLB, the NHL, Formula 1, OpenF1, Jolpica, Sleeper or any league or team.</p>
          </Section>
        </article>
      </div>
      <Footer />
    </main>
  );
}
