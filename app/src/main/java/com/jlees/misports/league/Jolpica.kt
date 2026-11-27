// Formula 1's standings and results from Jolpica (api.jolpi.ca, the community successor to the Ergast API: free,
// keyless, every season since 1950). ESPN's F1 data is thin outside race weekends; this fills the league page (driver
// and constructor standings, the season's winners) and a finished race's full result. Pure parsing below the fetches.
package com.jlees.misports.league

import com.jlees.misports.sports.*
import java.time.Instant
import java.time.ZoneOffset

object Jolpica {
    private const val BASE = "https://api.jolpi.ca/ergast/f1"

    fun drivers(): StatTable = parseDrivers(Http.get("$BASE/current/driverStandings.json"))
    fun constructors(): StatTable = parseConstructors(Http.get("$BASE/current/constructorStandings.json"))
    fun winners(): StatTable = parseWinners(Http.get("$BASE/current/results/1.json"))

    /** The full result of the race on [g]'s date (the season's race within a day of it), or null if it isn't one. */
    fun raceResult(g: Game): Extra? {
        val day = Instant.ofEpochMilli(g.start).atOffset(ZoneOffset.UTC).toLocalDate()
        val races = parseJson(Http.get("$BASE/${day.year}/races.json?limit=40"))["MRData"]["RaceTable"]["Races"].list
        val race = races.firstOrNull { r -> r["date"].str?.let { kotlin.math.abs(java.time.LocalDate.parse(it).toEpochDay() - day.toEpochDay()) <= 1 } == true } ?: return null
        return parseResult(Http.get("$BASE/${day.year}/${race["round"].str}/results.json"))
    }
}

private fun standingsList(text: String) = parseJson(text)["MRData"]["StandingsTable"]["StandingsLists"][0]
private fun round(text: String) = standingsList(text)["round"].str?.let { "After round $it" } ?: ""

internal fun parseDrivers(text: String): StatTable {
    val rows = standingsList(text)["DriverStandings"].list.map { s ->
        val d = s["Driver"]
        StatRow("${s["position"].str ?: ""}  ${d["givenName"].str?.first() ?: ""}. ${d["familyName"].str ?: ""}",
            listOf(s["Constructors"][0]["name"].str ?: "", s["points"].str ?: "", s["wins"].str ?: ""))
    }
    return StatTable(round(text), listOf("TEAM", "PTS", "WINS"), rows)
}

internal fun parseConstructors(text: String): StatTable {
    val rows = standingsList(text)["ConstructorStandings"].list.map { s ->
        StatRow("${s["position"].str ?: ""}  ${s["Constructor"]["name"].str ?: ""}", listOf(s["points"].str ?: "", s["wins"].str ?: ""))
    }
    return StatTable(round(text), listOf("PTS", "WINS"), rows)
}

internal fun parseWinners(text: String): StatTable {
    val rows = parseJson(text)["MRData"]["RaceTable"]["Races"].list.map { r ->
        val w = r["Results"][0]
        StatRow("R${r["round"].str ?: ""}  ${(r["raceName"].str ?: "").replace("Grand Prix", "GP")}",
            listOf("${w["Driver"]["givenName"].str?.first() ?: ""}. ${w["Driver"]["familyName"].str ?: ""}", w["Constructor"]["name"].str ?: ""))
    }.asReversed()
    return StatTable("", listOf("WINNER", "TEAM"), rows)
}

/** A race's classification: place, driver and team, then time or gap (or why they stopped), points. */
internal fun parseResult(text: String): Extra? {
    val race = parseJson(text)["MRData"]["RaceTable"]["Races"][0] ?: return null
    val lines = race["Results"].list.map { r ->
        val d = r["Driver"]
        val time = r["Time"]["time"].str ?: r["status"].str ?: ""
        "P${r["positionText"].str ?: ""}" to "${d["givenName"].str?.first() ?: ""}. ${d["familyName"].str ?: ""} · ${r["Constructor"]["name"].str ?: ""} · $time · ${r["points"].str ?: "0"} pts"
    }
    return if (lines.isEmpty()) null else Extra("Result: ${race["raceName"].str ?: ""}", "Jolpica", lines)
}
