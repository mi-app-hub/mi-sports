// Team logos, flags and headshots: fetched once at the size they're drawn (ESPN's image combiner shrinks them on its
// side), kept in memory and in the cache folder, and shared with the widgets. Every image shown is cached: stored as
// WebP (about a tenth of the PNG ESPN sends for a photo), one copy per image (sizes snap to 64, 128 or 256 pixels), the
// least recently used going first once the folder passes its budget. A few lines instead of an image library: they're
// all small, all from a handful of hosts, and widgets need plain bitmaps anyway.
package com.jlees.misports.sports

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.jlees.misports.ui.common.LocalUi
import com.jlees.misports.ui.common.Txt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object Logos {
    /** Sized in bytes: an eighth of what the app may use (logos are small, but 256px ones add up). */
    private val mem = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    /** The cache folder's budget on disk: about 5,000 images (each a few KB, held in at least a 4 KB block). */
    private const val MAX_BYTES = 20L * 1024 * 1024
    /** Images that couldn't be had, and when: not asked for again for 5 minutes (a list scrolling back would ask each time). */
    private val failed = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun recentlyFailed(key: String) = (failed[key] ?: 0L) > System.currentTimeMillis() - 5 * 60_000L

    /** The address to fetch [src] at [px] pixels: ESPN's own images through its resizer, anything else as it is. */
    private fun sized(raw: String, px: Int): String {
        // never in the clear: ESPN's data names some images with http://, and every host here serves https
        val src = if (raw.startsWith("http://")) "https://" + raw.removePrefix("http://") else raw
        val path = src.substringAfter("a.espncdn.com", "").substringBefore('?')
        return if (path.startsWith("/i/") && !path.startsWith("/i/combiner")) "https://a.espncdn.com/combiner/i?img=$path&w=$px&h=$px&scale=crop&cquality=80" else src
    }

    // (an image with a fallback: only the image itself, so a flag already in memory doesn't stand in before the photo is tried)
    fun cached(src: String?, px: Int): Bitmap? = src?.substringBefore('\n')?.let { mem.get("${sizeBucket(px)}:$it") }

    /** [src] at about [px] pixels, from memory, the cache folder, or the network; null when it can't be had. Never on the main thread. */
    fun load(ctx: Context, src: String?, px: Int): Bitmap? {
        if (src.isNullOrBlank()) return null
        // an image with a fallback behind it (withFallback): the first that can be had
        if ('\n' in src) return src.split('\n').firstNotNullOfOrNull { load(ctx, it, px) }
        val size = sizeBucket(px)
        val key = "$size:$src"
        mem.get(key)?.let { return it }
        val file = File(dir(ctx), md5(key))
        var bmp = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
        // read: it's in use, so the trim keeps it (it goes by when each file was last used, not when it was fetched)
        if (bmp != null) file.setLastModified(System.currentTimeMillis())
        if (bmp == null && recentlyFailed(key)) return null
        // Settings › Downloads › Logos & Photos off: only what's kept
        if (bmp == null && !com.jlees.misports.data.Downloads.images) return null
        // ESPN said it has no such image lately (a player without a photo): not asked again for a day, across launches
        val none = File(dir(ctx), md5(key) + ".none")
        if (bmp == null && none.exists() && System.currentTimeMillis() - none.lastModified() < 24 * 3_600_000L) return null
        if (bmp == null) bmp = runCatching {
            val c = URL(sized(src, size)).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            try {
                // a definite "none" (404 and the like), not a dropped connection: remember it on disk
                if (c.responseCode != 200) { if (c.responseCode in 400..499) runCatching { none.writeBytes(ByteArray(0)) }; return@runCatching null }
                val bytes = c.inputStream.use { it.readBytes() }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { shrunk(it, size) }?.also { b -> file.writeBytes(compact(b, bytes)) }
            } finally { c.disconnect() }
        }.getOrNull()
        if (bmp == null) { if (failed.size > 200) failed.clear(); failed[key] = System.currentTimeMillis() }
        bmp?.let { mem.put(key, it) }
        return bmp
    }

    private fun dir(ctx: Context) = File(ctx.cacheDir, "logos").apply { mkdirs() }

    /** Keeps the cache folder within [MAX_BYTES], the least recently used going first (run at launch, off the main thread). */
    fun trim(ctx: Context) {
        // "no such image" markers count for a day (they take no space, so the budget alone would never clear them)
        dir(ctx).listFiles { f -> f.name.endsWith(".none") && System.currentTimeMillis() - f.lastModified() > 24 * 3_600_000L }?.forEach { it.delete() }
        val files = dir(ctx).listFiles() ?: return
        overBudget(files.map { it.lastModified() to it.diskBytes() }, MAX_BYTES).forEach { files[it].delete() }
    }

    /** How much the cache folder takes on disk, in bytes (whole 4 KB blocks, as the disk holds them). Off the main thread. */
    fun cachedBytes(ctx: Context): Long = dir(ctx).listFiles()?.sumOf { it.diskBytes() } ?: 0L

    /** Forgets every image, in memory and on disk: each is fetched again the next time it shows (a team's new logo). Off the main thread. */
    fun clear(ctx: Context) {
        mem.evictAll(); failed.clear()
        dir(ctx).listFiles()?.forEach { it.delete() }
    }

    /** [b] no bigger than [px] across (an image from a host that doesn't resize comes whole). */
    private fun shrunk(b: Bitmap, px: Int): Bitmap {
        val side = maxOf(b.width, b.height)
        if (side <= px) return b
        val k = px.toFloat() / side
        return Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true)
    }

    /** What to keep on disk for [b]: WebP at 80% (a photo's PNG is ten times bigger), or [original] when that's smaller. */
    private fun compact(b: Bitmap, original: ByteArray): ByteArray {
        val format = if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
        val webp = runCatching { java.io.ByteArrayOutputStream().also { b.compress(format, 80, it) }.toByteArray() }.getOrNull()
        return if (webp != null && webp.isNotEmpty() && webp.size < original.size) webp else original
    }

}

/** A file name for [s] (a web address): its MD5 in hex. */
internal fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

/** The size an image is fetched and kept at for [px] pixels: 64, 128 or 256, so one copy serves every size near it. */
internal fun sizeBucket(px: Int) = when { px <= 64 -> 64; px <= 128 -> 128; else -> 256 }

/** What [this] file takes on disk: whole 4 KB blocks (a 2 KB logo still takes 4 KB). */
internal fun File.diskBytes() = (length() + 4095) / 4096 * 4096

/**
 * Which cached files to delete to bring them within [budget] bytes: [files] are (last used, size); the most recently
 * used are kept, the rest (by index) go.
 */
internal fun overBudget(files: List<Pair<Long, Long>>, budget: Long): List<Int> {
    var total = 0L
    return files.indices.sortedByDescending { files[it].first }.filter { i -> total += files[i].second; total > budget }
}

/**
 * A logo or photo at [size]: drawn as it loads; until then (or when there's none) a monogram of [name] in a circle
 * coloured from the name, as mi. shows any image it lacks.
 */
@Composable
fun Logo(src: String?, name: String, size: Dp, modifier: Modifier = Modifier, round: Boolean = false) {
    val ctx = LocalContext.current
    val px = (size.value * ctx.resources.displayMetrics.density).toInt().coerceIn(24, 256)
    val bmp by produceState(Logos.cached(src, px), src, px) { if (value == null) value = withContext(Dispatchers.IO) { Logos.load(ctx, src, px) } }
    val shape = Modifier.size(size).then(if (round) Modifier.clip(CircleShape) else Modifier)
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, modifier.then(shape), contentScale = ContentScale.Fit)
    else {
        val ui = LocalUi.current
        Box(modifier.then(shape).clip(CircleShape).background(monogramColor(name)), contentAlignment = Alignment.Center) {
            Txt(name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "", size.value * 0.45f, Color.White, ui.extrabold, scaled = false)
        }
    }
}

/** A colour from a name, the same every time (mi.'s monogram rule: hsl(hash, 45%, 42%)). */
fun monogramColor(name: String) = Color.hsl(((name.hashCode() % 360) + 360f) % 360f, 0.45f, 0.42f)
