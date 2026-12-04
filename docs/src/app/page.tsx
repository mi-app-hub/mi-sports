"use client";

import { motion } from "framer-motion";
import { getAssetPath } from "@/lib/asset";
import { Download, ChevronRight, Zap, Shield, Sparkles, Check, Star, Trophy } from "lucide-react";
import { Navbar } from "@/components/navbar";
import { Footer } from "@/components/footer";
import { DeviceMockup } from "@/components/device-mockup";


export default function Home() {
  const GITHUB_URL = "https://github.com/mi-app-hub/mi-sports";

  return (
    <main className="min-h-screen bg-surface-container-low text-on-surface overflow-x-hidden transition-colors duration-300">
      <Navbar />

      {/* Hero Section */}
      <section className="pt-32 sm:pt-48 pb-16 sm:pb-20 px-6 relative">
        <div className="absolute top-20 left-1/2 -translate-x-1/2 w-full max-w-[600px] h-[300px] sm:h-[600px] bg-primary/10 rounded-full blur-[80px] sm:blur-[120px] -z-10" />

        <div className="max-w-6xl mx-auto grid lg:grid-cols-2 gap-12 sm:gap-16 items-center text-center lg:text-left">
          <motion.div initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.6 }}>
            <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-primary-container text-primary text-[10px] sm:text-xs font-bold tracking-widest uppercase mb-6 border border-primary/20">
               <Sparkles size={14} />
               Coming Soon · For Android
            </div>
            <h1 className="text-4xl sm:text-6xl lg:text-7xl font-extrabold tracking-tighter mb-6 leading-[1.1]">
              Your games, <span className="text-primary italic">nothing else</span>.
            </h1>
            <p className="text-base sm:text-xl text-on-surface-variant mb-8 max-w-lg mx-auto lg:mx-0 leading-relaxed font-medium">
              Follow teams, players or whole leagues, and their games come together on one timeline: today first, past results above, games to come below, with whatever&apos;s on now standing out. Box scores, plays, odds, rosters, depth charts and standings are a tap away. No accounts, no ads, no tracking.
            </p>
            <div className="flex flex-col sm:flex-row justify-center lg:justify-start gap-4">
              <a href="#download" className="flex items-center justify-center gap-2 bg-primary text-on-primary px-8 py-4 rounded-2xl font-bold text-lg hover:shadow-xl hover:shadow-primary/25 transition-all active:scale-95">
                <Download size={20} />
                Download APK
              </a>
              <a href={GITHUB_URL} className="flex items-center justify-center gap-2 bg-surface-container-high px-8 py-4 rounded-2xl font-bold text-lg hover:bg-surface-container-highest transition-all border border-outline-variant">
                View on GitHub
                <ChevronRight size={20} />
              </a>
            </div>
          </motion.div>

          <motion.div
            initial={{ opacity: 0, scale: 0.9 }}
            animate={{ opacity: 1, scale: 1 }}
            transition={{ duration: 0.8, delay: 0.2 }}
            className="relative flex justify-center lg:justify-end mt-8 lg:mt-0"
          >
            <DeviceMockup src="/images/home.jpg" color="orange" />
          </motion.div>
        </div>
      </section>

      {/* Quick Specs Section */}
      <section className="py-16 sm:py-24 border-y border-outline-variant bg-surface-container">
        <div className="max-w-6xl mx-auto px-6 grid sm:grid-cols-2 md:grid-cols-3 gap-8 sm:gap-12">
           <FeatureBrief icon={<Star size={24} />} title="Only What You Follow" desc="Teams, players and leagues. Nothing else crowds the page." />
           <FeatureBrief icon={<Zap size={24} />} title="Live" desc="Scores refresh while a game is on, and stop when nothing is." />
           <FeatureBrief icon={<Shield size={24} />} title="Private by Default" desc="No accounts, no tracking. What you follow never leaves your phone." />
        </div>
      </section>

      {/* Detailed Features: Alternating Sections */}
      <div className="space-y-24 sm:space-y-32 py-24 sm:py-32">

        <FeatureDetail
          image="/images/home.jpg"
          tag="Timeline"
          tagColor="text-primary bg-primary-container border-primary/20"
          title="Today first. Years either way."
          description="The scores open at today. Scroll up through past results, down through games to come: three years back and a year ahead, each day split by league. A game that's on now is bigger, with a red LIVE badge, so it's easy to spot."
          bullets={[
            "Your teams and players first",
            "Live scores refresh every 15, 30 or 60 seconds",
            "The odds under games to come",
            "Pin a game to your notifications"
          ]}
          imageSide="right"
          glowColor="orange"
        />

        <FeatureDetail
          image="/images/calendar.jpg"
          tag="Calendar"
          tagColor="text-tertiary bg-tertiary-container border-tertiary/20"
          title="Every day you have games."
          description="Swipe the Pill up for the calendar. Each day shows how many of your games are on it, today is ringed, and a dot marks a game that's live. Pick a day for its games."
          bullets={[
            "Only what you follow",
            "Swipe between months",
            "Search a day's games",
            "Today a tap away"
          ]}
          imageSide="left"
          glowColor="purple"
        />

        <FeatureDetail
          image="/images/team.jpg"
          tag="Teams"
          tagColor="text-secondary bg-secondary-container border-secondary/20"
          title="A team at a glance."
          description="Its next game (or the one on now), its form as wins and losses, its last result and where it stands. Then its schedule, roster with injuries, NFL depth chart, standings, season stats and news."
          bullets={[
            "Form, next and last game",
            "Rosters, injuries and depth charts",
            "Standings with every team's logo",
            "Follow with one tap"
          ]}
          imageSide="right"
          glowColor="cyan"
        />

        <FeatureDetail
          image="/images/player.jpg"
          tag="Players"
          tagColor="text-tertiary bg-tertiary-container border-tertiary/20"
          title="Follow a player, too."
          description="A player's page has their info at a glance, this season's numbers, their game log and career. Follow them and their games join your timeline. For NFL players: where they sit on the depth chart, any injury, and their fantasy points."
          bullets={[
            "Info tiles, season and career",
            "A game-by-game log",
            "NFL depth chart and fantasy points",
            "Their team's games on your timeline"
          ]}
          imageSide="left"
          glowColor="pink"
        />

        <FeatureDetail
          image="/images/tournament.jpg"
          tag="Tournaments"
          tagColor="text-primary bg-primary-container border-primary/20"
          title="Every bracket, every round."
          description="Search any playoff, cup or event, from the Super Bowl and March Madness to Wimbledon and the World Cup, and follow it as a bracket: lines join each matchup to the next, and the round names stay at the top as you scroll. This season and last come first, with every season before a tap away."
          bullets={[
            "Postseasons, cups, tennis, golf, races and fights",
            "Seeds, series scores and every game",
            "Past seasons, some back to 1970",
            "Linked from every game it's part of"
          ]}
          imageSide="right"
          glowColor="blue"
        />

        <FeatureDetail
          image="/images/delay.jpg"
          tag="Score Delay"
          tagColor="text-primary bg-primary-container border-primary/20"
          title="No spoilers on a stream that runs behind."
          description="Score Delay holds scores back in your notifications by up to 10 minutes, so a goal or a final score never arrives before your stream shows it. The live notification shows the game as it stood that long ago, and the app itself always has the real score."
          bullets={[
            "Big Moments, Final Scores and the live notification",
            "Off, or 1 to 10 minutes",
            "A delay of its own for any team, player or league",
            "The longer delay wins when two of yours meet"
          ]}
          imageSide="left"
          glowColor="orange"
        />

        <Leagues />

      </div>

      {/* Download CTA */}
      <section id="download" className="py-20 sm:py-40 bg-primary-container text-on-primary-container rounded-[2rem] sm:rounded-[4rem] mx-4 mb-20 relative overflow-hidden">
        <div className="absolute top-0 left-0 w-full h-full opacity-40 pointer-events-none">
           <div className="absolute top-[-10%] left-[-10%] w-[40%] h-[40%] bg-primary rounded-full blur-[120px]" />
           <div className="absolute bottom-[-10%] right-[-10%] w-[40%] h-[40%] bg-tertiary rounded-full blur-[120px]" />
        </div>
        <div className="max-w-3xl mx-auto px-6 text-center relative z-10">
          <h2 className="text-4xl sm:text-6xl font-extrabold mb-8 tracking-tighter">Coming soon.</h2>
          <p className="text-lg sm:text-xl opacity-70 mb-12 font-medium">
            mi. Sports isn&apos;t released yet. The first release will be on GitHub; until then, you can build it from source.
          </p>
          <div className="flex flex-col items-center gap-6">
             <a href={GITHUB_URL} className="group flex items-center gap-4 bg-primary text-on-primary px-8 py-4 sm:px-12 sm:py-6 rounded-2xl sm:rounded-3xl font-black text-xl sm:text-2xl hover:scale-105 active:scale-95 transition-all shadow-2xl shadow-primary/30">
               <Download size={28} />
               View on GitHub
             </a>
             <span className="text-sm opacity-40 font-bold tracking-widest uppercase">Requires Android 8.0+</span>
          </div>
        </div>
      </section>

      {/* More mi. Apps: every other app in the family (mi-brand's family table) */}
      <section id="more-apps" className="max-w-6xl mx-auto px-6 pb-24">
        <h2 className="text-3xl sm:text-4xl font-extrabold tracking-tighter mb-8 text-center">More mi. Apps</h2>
        <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-4 max-w-5xl mx-auto">
          {MORE_APPS.map((a) => (
            <a key={a.name} href={a.site} className="flex items-center gap-4 p-5 rounded-3xl bg-surface-container hover:bg-surface-container-high transition-colors">
              {/* its initial shows if its icon is ever missing */}
              <span className="relative w-14 h-14 rounded-2xl shrink-0 bg-[#0D0D0F] text-on-primary-container flex items-center justify-center font-black text-xl overflow-hidden">
                {a.name.replace("mi. ", "").charAt(0)}
                <img src={a.icon} alt={`${a.name} icon`} className="absolute inset-0 w-full h-full" onError={(e) => { e.currentTarget.style.display = "none"; }} />
              </span>
              <span className="min-w-0">
                <span className="block font-extrabold text-lg">{a.name}</span>
                <span className="block text-sm text-on-surface-variant">{a.line}</span>
              </span>
              <ChevronRight size={20} className="ml-auto shrink-0 text-on-surface-variant" />
            </a>
          ))}
        </div>
      </section>

      {/* Footer */}
      <Footer />
    </main>
  );
}

/**
 * Every other mi. app (the family table in the mi-brand skill), released or not, each linking to its own site. Their
 * icons are copies of each app's docs/public/icon.png at 192px (public/apps/), refreshed when an app's icon changes.
 */
const MORE_APPS = [
  { name: "mi. Browser", line: "A simple, private browser built around one Pill", slug: "browser" },
  { name: "mi. Notes", line: "Notes in folders on one calm page", slug: "notes" },
  { name: "mi. Budget", line: "Your purchases, budgets and subscriptions, private on your phone", slug: "budget" },
  { name: "mi. Edits", line: "A simple, private video and audio editor", slug: "edits" },
  { name: "mi. Weather", line: "Every detail of the weather where you are, all inside the app", slug: "weather" },
].map((a) => ({ ...a, site: `https://mi-app-hub.github.io/mi-${a.slug}/`, icon: getAssetPath(`/apps/mi-${a.slug}.png`) }));

/** The leagues mi. Sports covers. */
function Leagues() {
  const leagues = ["NFL", "NBA", "MLB", "NHL", "WNBA", "UFL", "G League", "College Football", "Men's College Basketball", "Women's College Basketball", "College Baseball", "Men's College Hockey", "Women's College Hockey", "Women's College Volleyball", "Women's College Field Hockey", "Premier League", "LaLiga", "Bundesliga", "Serie A", "Ligue 1", "MLS", "NWSL", "Liga MX", "Champions League", "Europa League", "World Cup", "Six Nations", "Premiership Rugby", "NRL", "AFL", "Lacrosse", "Formula 1", "IndyCar", "NASCAR", "PGA Tour", "LPGA", "DP World Tour", "LIV Golf", "ATP & WTA Tennis", "UFC", "Bellator"];
  return (
    <section className="max-w-6xl mx-auto px-6">
      <motion.div
        initial={{ opacity: 0, y: 20 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true }} transition={{ duration: 0.6 }}
        className="rounded-[2rem] sm:rounded-[3rem] bg-surface-container p-8 sm:p-14 grid lg:grid-cols-2 gap-10 items-center"
      >
        <div className="space-y-6 text-center lg:text-left">
          <span className="inline-flex items-center gap-2 px-4 py-1.5 rounded-full text-[10px] sm:text-xs font-bold tracking-[0.2em] uppercase bg-tertiary-container text-on-tertiary-container">
            <Trophy size={14} /> Leagues
          </span>
          <h3 className="text-3xl sm:text-4xl lg:text-5xl font-extrabold tracking-tighter leading-tight">Every league you watch.</h3>
          <p className="text-base sm:text-xl text-on-surface-variant leading-relaxed font-medium">
            Follow a whole league for every game, or just the teams and players you care about. Browse any league&apos;s scores, teams and standings without following it.
          </p>
        </div>
        <div className="flex flex-wrap gap-3 justify-center lg:justify-start">
          {leagues.map((name) => (
            <span key={name} className="inline-flex items-center gap-2 pl-3 pr-4 py-2.5 rounded-full bg-surface-container-highest text-on-surface font-bold text-sm sm:text-base">
              <Check size={16} className="text-primary" /> {name}
            </span>
          ))}
        </div>
      </motion.div>
    </section>
  );
}

function FeatureBrief({ icon, title, desc }: { icon: React.ReactNode, title: string, desc: string }) {
  return (
    <div className="space-y-3">
      <div className="bg-primary-container text-on-primary-container w-12 h-12 flex items-center justify-center rounded-full mb-4">
        {icon}
      </div>
      <h4 className="font-bold text-lg tracking-tight">{title}</h4>
      <p className="text-on-surface-variant leading-relaxed font-medium">{desc}</p>
    </div>
  );
}

function FeatureDetail({ image, tag, tagColor, title, description, bullets, imageSide, glowColor }: any) {
  const content = (
    <motion.div 
      initial={{ opacity: 0, x: imageSide === 'right' ? -30 : 30 }}
      whileInView={{ opacity: 1, x: 0 }}
      viewport={{ once: true }}
      transition={{ duration: 0.8 }}
      className="flex-1 space-y-8 text-center lg:text-left"
    >
      <div className="space-y-4">
        <span className={`inline-block px-4 py-1.5 rounded-full text-[10px] sm:text-xs font-bold tracking-[0.2em] uppercase border ${tagColor}`}>
          {tag}
        </span>
        <h3 className="text-3xl sm:text-4xl lg:text-5xl font-extrabold tracking-tighter leading-tight">{title}</h3>
        <p className="text-base sm:text-xl text-on-surface-variant leading-relaxed font-medium">
          {description}
        </p>
      </div>
      <ul className="space-y-4 inline-block lg:block text-left">
        {bullets.map((b: string) => (
          <li key={b} className="flex items-center gap-3 font-bold text-on-surface text-sm sm:text-base">
            <div className={`w-2 h-2 rounded-full shrink-0 ${
              glowColor === 'blue' ? 'bg-primary' : 
              glowColor === 'purple' ? 'bg-tertiary' : 
              glowColor === 'pink' ? 'bg-tertiary' : 'bg-secondary'
            }`} />
            {b}
          </li>
        ))}
      </ul>
    </motion.div>
  );

  const imgBlock = (
    <div className="flex-1 flex justify-center mt-8 lg:mt-0">
      <DeviceMockup src={image} color={glowColor} />
    </div>
  );

  return (
    <section className="max-w-6xl mx-auto px-6">
      <div className={`flex flex-col ${imageSide === 'right' ? 'lg:flex-row' : 'lg:flex-row-reverse'} items-center gap-12 lg:gap-20`}>
        {content}
        {imgBlock}
      </div>
    </section>
  );
}
