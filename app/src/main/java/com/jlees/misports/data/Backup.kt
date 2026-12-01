// Backup and restore: one .misportsdata file, a zip holding data.json ({settings, follows, players, leagues, pins}). No cloud, no account: the
// user puts the file wherever they like. Unknown keys are ignored, so an older app reads a newer backup. Scores aren't
// in it: they're fetched again.
package com.jlees.misports.data

import android.content.Context
import android.net.Uri
import com.jlees.misports.sports.League
import com.jlees.misports.sports.Player
import com.jlees.misports.sports.Team
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ImportError(val title: String, message: String) : Exception(message)

@Serializable
class Backup(
    val settings: Settings = Settings(),
    /** The teams you follow (the name from before players and leagues could be followed: kept, so old backups read). */
    val follows: List<Team> = emptyList(),
    val players: List<Player> = emptyList(),
    val leagues: List<League> = emptyList(),
    /** Teams, players and leagues whose every game is pinned to the notifications. */
    val pins: com.jlees.misports.sports.Follows = com.jlees.misports.sports.Follows(),
)

object DataTransfer {
    fun exportTo(ctx: Context, uri: Uri, backup: Backup) {
        ctx.contentResolver.openOutputStream(uri)?.use { out ->
            ZipOutputStream(out).use { zip -> zip.putNextEntry(ZipEntry("data.json")); zip.write(encode(backup).toByteArray()); zip.closeEntry() }
        } ?: throw ImportError("Couldn't Save", "The file couldn't be opened.")
    }

    fun import(ctx: Context, uri: Uri): Backup {
        var raw: ByteArray? = null
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name == "data.json") raw = java.io.ByteArrayOutputStream().also { zip.copyCapped(it, MAX_DATA) }.toByteArray()
                }
            }
        }
        return decode(String(raw ?: throw ImportError("Not a Backup", "Choose a file exported from mi. Sports.")))
    }

    fun encode(b: Backup): String = json.encodeToJsonElement(b).toString()

    /** data.json read back, repaired and brought up to date. */
    fun decode(text: String): Backup {
        val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: throw ImportError("Not a Backup", "This file doesn't hold mi. Sports data.")
        val b = runCatching { json.decodeFromJsonElement<Backup>(obj) }.getOrNull() ?: throw ImportError("Not a Backup", "This file doesn't hold mi. Sports data.")
        return Backup(
            b.settings.sanitized().migrated(), b.follows.filter { it.id.isNotBlank() }.distinctBy { it.key },
            b.players.filter { it.id.isNotBlank() }.distinctBy { it.key }, b.leagues.distinct(),
            b.pins.copy(teams = b.pins.teams.filter { it.id.isNotBlank() }.distinctBy { it.key }, players = b.pins.players.filter { it.id.isNotBlank() }.distinctBy { it.key }, leagues = b.pins.leagues.distinct()),
        )
    }

    // a backup is a file from anywhere: what's in it is read only up to a size no real one comes near
    private const val MAX_DATA = 8L shl 20

    private fun java.io.InputStream.copyCapped(out: java.io.OutputStream, max: Long) {
        val buf = ByteArray(64 * 1024); var total = 0L
        while (true) {
            val n = read(buf); if (n < 0) break
            total += n
            if (total > max) throw ImportError("Not a Backup", "This file is too big to be an mi. Sports backup.")
            out.write(buf, 0, n)
        }
    }
}
