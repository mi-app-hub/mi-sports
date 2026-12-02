// What mi. Sports may download without being asked (Settings › Downloads), as last saved, for the work that runs
// without the app's screens to ask: images (also drawn by widgets and the live notification) and pages' repeat fetches.
// Set from the settings when they load (SportsData) and whenever they change (SportsViewModel).
package com.jlees.misports.data

object Downloads {
    /** Pages fetch again by themselves while live (rememberLoad's `every`). */
    @Volatile var autoRefresh = true
    /** Logos and photos fetched from the network (Logos.load); off: only those already kept. */
    @Volatile var images = true

    fun follow(s: Settings) { autoRefresh = s.autoRefresh; images = s.downloadImages }
}
