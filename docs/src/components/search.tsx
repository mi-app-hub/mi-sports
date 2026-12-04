"use client";

import { Code2, FileText, Search as SearchIcon, Settings2, Shield, User, X } from "lucide-react";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { highlight } from "@/hooks/useHighlight";
import { getAssetPath } from "@/lib/asset";

interface SearchResult {
  title: string;
  type: "User Guide" | "Dev Guide" | "Settings" | "Architecture";
  href: string;
  excerpt: string;
}

const MOCK_DATA: SearchResult[] = [
  // User Guide
  { title: "The Pill", type: "User Guide", href: "/user#the-pill", excerpt: "Follow, the calendar, Following, Settings, search and the ⋮ menu." },
  { title: "Follow a Team, Player or League", type: "User Guide", href: "/user#following", excerpt: "Tap + to search every team, player and league; Follow from any page, or a star in a list." },
  { title: "The Timeline", type: "User Guide", href: "/user#timeline", excerpt: "Today first: scroll up for past results, down for games to come." },
  { title: "Live Games", type: "User Guide", href: "/user#timeline", excerpt: "Bigger, with a red LIVE badge; scores refresh while a game is on." },
  { title: "The Calendar", type: "User Guide", href: "/user#calendar", excerpt: "Swipe the Pill up: how many of your games are on each day." },
  { title: "Games", type: "User Guide", href: "/user#games", excerpt: "Summary, box score, plays, team stats, odds and win chance." },
  { title: "Teams", type: "User Guide", href: "/user#teams", excerpt: "Form, next and last game, roster, injuries, depth chart, standings, stats, news." },
  { title: "Players", type: "User Guide", href: "/user#players", excerpt: "Info tiles, season numbers, game log, career, and NFL fantasy points." },
  { title: "Leagues", type: "User Guide", href: "/user#leagues", excerpt: "Browse a league's scores, teams and standings without following it." },
  { title: "Formula 1 Standings", type: "User Guide", href: "/user#leagues", excerpt: "Drivers, constructors and the season's winners." },
  { title: "Pin a Game", type: "User Guide", href: "/user#pin", excerpt: "Its live score in an ongoing notification, gone at full time." },
  { title: "Alerts", type: "User Guide", href: "/user#pin", excerpt: "Live Notification, Big Moments, Game Starting and Final Scores." },
  { title: "Score Delay", type: "User Guide", href: "/user#delay", excerpt: "Hold scores back in notifications so they don't spoil a stream." },
  { title: "Widgets", type: "User Guide", href: "/user#widgets", excerpt: "Following, Team, Player, League and Standings, in the app's theme." },
  { title: "Search", type: "User Guide", href: "/user#search", excerpt: "Hold the Pill to find teams and players in every league." },
  { title: "Tournaments", type: "User Guide", href: "/user#tournaments", excerpt: "Brackets, seeds and games for every playoff, cup and event, every season." },
  { title: "Privacy Policy", type: "User Guide", href: "/privacy", excerpt: "mi. Sports collects no personal data: what stays on your device and every connection it makes." },
  // Settings
  { title: "Odds", type: "Settings", href: "/user#setting-odds", excerpt: "Show the betting line on games still to come." },
  { title: "Refresh", type: "Settings", href: "/user#setting-refresh", excerpt: "How often live scores update: 15s, 30s or 60s." },
  { title: "Live Notification", type: "Settings", href: "/user#setting-live-notification", excerpt: "Your teams' games pinned with the live score." },
  { title: "Big Moments", type: "Settings", href: "/user#setting-big-moments", excerpt: "Every score and lead change." },
  { title: "Game Starting", type: "Settings", href: "/user#setting-game-starting", excerpt: "A heads-up 15 minutes before." },
  { title: "Final Scores", type: "Settings", href: "/user#setting-final-scores", excerpt: "The result when they finish." },
  { title: "Score Delay", type: "Settings", href: "/user#setting-score-delay", excerpt: "Hold scores back in notifications by up to 10 minutes." },
  { title: "Specific Delays", type: "Settings", href: "/user#setting-specific-delays", excerpt: "A delay of its own for a team, player or league." },
  { title: "Background Updates", type: "Settings", href: "/user#setting-background-updates", excerpt: "Keep widgets up to date while closed." },
  { title: "Auto Refresh", type: "Settings", href: "/user#setting-auto-refresh", excerpt: "Scores update by themselves while you watch." },
  { title: "Logos & Photos", type: "Settings", href: "/user#setting-logos-and-photos", excerpt: "Team logos and player photos as they show." },
  { title: "Tournament Lists", type: "Settings", href: "/user#setting-tournament-lists", excerpt: "Golf, racing, fight and tennis schedules for search." },
  { title: "Update Checks", type: "Settings", href: "/user#setting-update-checks", excerpt: "Look for a new version once a day." },
  { title: "Theme", type: "Settings", href: "/user#setting-theme", excerpt: "Light, Dark or System." },
  { title: "Accent Color", type: "Settings", href: "/user#setting-accent-color", excerpt: "Your wallpaper's colours, or one of mi.'s." },
  { title: "Pull to Refresh", type: "Settings", href: "/user#setting-pull-to-refresh", excerpt: "Pull down at the top of a game to refresh it." },
  { title: "App Icon", type: "Settings", href: "/user#setting-app-icon", excerpt: "The home-screen icon dark or light, picked from previews." },
  { title: "Back Up", type: "Settings", href: "/user#setting-back-up", excerpt: "What you follow and your settings, in one file." },
  { title: "Data Sources", type: "Settings", href: "/user#setting-data-sources", excerpt: "ESPN, MLB, NHL, OpenF1, Jolpica and Sleeper." },
  // Dev Guide
  { title: "UI Reference", type: "Dev Guide", href: "/developer#ui-reference", excerpt: "Screenshots of the app's core screens." },
  { title: "Tech Stack", type: "Architecture", href: "/developer#tech-stack", excerpt: "Kotlin, Jetpack Compose, Material 3 Expressive, keyless sports data." },
  { title: "Project Structure", type: "Architecture", href: "/developer#project-structure", excerpt: "One package per feature: sports, league, home, pages, live, widgets." },
  { title: "Development Setup", type: "Dev Guide", href: "/developer#setup", excerpt: "Clone, build and run the project." },
];

export function Search() {
  const [isOpen, setIsOpen] = useState(false);
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<SearchResult[]>([]);
  const [mounted, setMounted] = useState(false);
  const searchRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setMounted(true);
  }, []);

  useEffect(() => {
    if (query.trim() === "") {
      setResults([]);
      return;
    }
    const filtered = MOCK_DATA.filter(item =>
      item.title.toLowerCase().includes(query.toLowerCase()) ||
      item.excerpt.toLowerCase().includes(query.toLowerCase())
    );
    setResults(filtered);
  }, [query]);

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === "k" && (e.metaKey || e.ctrlKey)) {
        e.preventDefault();
        setIsOpen(true);
      }
      if (e.key === "Escape") setIsOpen(false);
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, []);

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (searchRef.current && !searchRef.current.contains(e.target as Node)) {
        setIsOpen(false);
      }
    };
    if (isOpen) {
      document.addEventListener("mousedown", handleClickOutside);
      document.body.style.overflow = 'hidden';
    } else {
      document.body.style.overflow = '';
    }
    return () => {
      document.removeEventListener("mousedown", handleClickOutside);
      document.body.style.overflow = '';
    };
  }, [isOpen]);

  const handleResultClick = (e: React.MouseEvent, href: string) => {
    setIsOpen(false);

    // Check if we're navigating to an anchor on the current page
    const [path, hash] = href.split('#');
    const currentPath = window.location.pathname.replace(getAssetPath(""), ""); // without the site's base path (/mi-sports)
    const normalizedPath = currentPath.endsWith('/') ? currentPath.slice(0, -1) : currentPath;
    const targetPath = path.endsWith('/') ? path.slice(0, -1) : path;

    if (hash && (normalizedPath === targetPath || targetPath === "")) {
      e.preventDefault();
      const element = document.getElementById(hash);
      if (element) {
        highlight(element);
        window.history.pushState(null, '', getAssetPath(href)); // the address, without a jump
      }
    }
  };

  const ModalContent = (
    <div className="fixed inset-0 z-[9999] bg-inverse-surface/40 backdrop-blur-md p-4 sm:p-4 flex items-start justify-center overflow-hidden">
      <div
        ref={searchRef}
        className="w-full max-w-2xl bg-surface-container-high rounded-4xl shadow-2xl border border-outline-variant overflow-hidden mt-12 sm:mt-20 flex flex-col max-h-[70vh] sm:max-h-[80vh]"
      >
        <div className="flex items-center p-4 sm:p-6 border-b border-outline-variant shrink-0">
          <SearchIcon className="text-on-surface-variant/80 mr-3 sm:mr-4" size={20} />
          <input
            autoFocus
            type="text"
            placeholder="Search..."
            className="flex-1 bg-transparent border-none outline-none text-lg sm:text-xl text-on-surface font-medium placeholder:text-on-surface-variant/60"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
          <button
            onClick={() => setIsOpen(false)}
            className="p-2 hover:bg-surface-container-high rounded-xl transition-colors ml-2"
          >
            <X size={20} className="text-on-surface-variant/80" />
          </button>
        </div>
        <div className="p-2 overflow-y-auto flex-1">
          {results.length > 0 ? (
            <div className="space-y-1">
              {results.map((result, idx) => (
                <Link
                  key={idx}
                  href={result.href}
                  onClick={(e) => handleResultClick(e, result.href)}
                  className="flex items-start gap-4 p-4 rounded-2xl hover:bg-surface-container-high transition-colors group"
                >
                  <div className="mt-1 p-2 rounded-lg bg-primary-container text-on-primary-container group-hover:bg-primary group-hover:text-on-primary transition-colors">
                    {result.type === "Settings" ? <Settings2 size={18} /> :
                      result.type === "Architecture" ? <Code2 size={18} /> :
                        result.title === "Privacy Commitment" ? <Shield size={18} /> :
                          result.type === "User Guide" ? <User size={18} /> : <FileText size={18} />}
                  </div>
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-2 mb-1">
                      <span className="font-bold text-on-surface truncate">{result.title}</span>
                      <span className="shrink-0 text-[9px] font-bold uppercase tracking-widest text-on-surface-variant/70 px-1.5 py-0.5 rounded-md border border-outline-variant">
                        {result.type}
                      </span>
                    </div>
                    <p className="text-xs sm:text-sm text-on-surface-variant line-clamp-2">{result.excerpt}</p>
                  </div>
                </Link>
              ))}
            </div>
          ) : query ? (
            <div className="p-12 text-center text-on-surface-variant/60">
              <p className="text-lg font-medium">No results found for &quot;{query}&quot;</p>
            </div>
          ) : (
            <div className="p-12 text-center text-on-surface-variant/60">
              <p className="text-sm font-medium">Try searching for &quot;Gestures&quot; or &quot;Tech Stack&quot;</p>
            </div>
          )}
        </div>
      </div>
    </div>
  );

  return (
    <>
      <button
        onClick={() => setIsOpen(true)}
        className="flex items-center justify-center gap-1 sm:gap-2 px-2 sm:px-4 py-2 rounded-xl bg-surface-container-high border border-outline-variant text-on-surface-variant/80 hover:bg-surface-container-highest transition-all text-xs sm:text-sm font-semibold w-full sm:max-w-sm"
      >
        <SearchIcon size={14} className="sm:size-4" />
        <span className="text-center">Search</span>
        <kbd className="hidden sm:inline-flex h-5 select-none items-center gap-1 rounded border border-outline-variant bg-surface-container-high px-1.5 font-mono text-[10px] font-bold opacity-100">
          <span className="text-xs">⌘</span>K
        </kbd>
      </button>

      {isOpen && mounted && createPortal(ModalContent, document.body)}
    </>
  );
}