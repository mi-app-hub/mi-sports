// Team logos, flags and headshots: fetched once at the size they're drawn (ESPN's image combiner shrinks them on its
// side), kept in memory and in the cache folder (capped), and shared with the widgets. A few lines instead of an
// image library: they're all small, all from a handful of hosts, and widgets need plain bitmaps anyway.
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
import androidx.compose.ui.unit.dp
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
    private const val MAX_FILES = 800

    /** The address to fetch [src] at [px] pixels: ESPN's own images through its resizer, anything else as it is. */
    private fun sized(raw: String, px: Int): String {
        // never in the clear: ESPN's data names some images with http://, and every host here serves https
        val src = if (raw.startsWith("http://")) "https://" + raw.removePrefix("http://") else raw
        val path = src.substringAfter("a.espncdn.com", "").substringBefore('?')
        return if (path.startsWith("/i/") && !path.startsWith("/i/combiner")) "https://a.espncdn.com/combiner/i?img=$path&w=$px&h=$px&scale=crop&cquality=80" else src
    }

    fun cached(src: String?, px: Int): Bitmap? = src?.let { mem.get("$px:$it") }

    /** [src] at [px] pixels, from memory, the cache folder, or the network; null when it can't be had. Never on the main thread. */
    fun load(ctx: Context, src: String?, px: Int): Bitmap? {
        if (src.isNullOrBlank()) return null
        val key = "$px:$src"
        mem.get(key)?.let { return it }
        val file = File(dir(ctx), md5(key))
        var bmp = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
        if (bmp == null) bmp = runCatching {
            val c = URL(sized(src, px)).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            try {
                if (c.responseCode != 200) return@runCatching null
                val bytes = c.inputStream.use { it.readBytes() }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { file.writeBytes(bytes) }
            } finally { c.disconnect() }
        }.getOrNull()
        bmp?.let { mem.put(key, it) }
        return bmp
    }

    private fun dir(ctx: Context) = File(ctx.cacheDir, "logos").apply { mkdirs() }

    /** Keeps the cache folder to its newest [MAX_FILES] (run at launch, off the main thread). */
    fun trim(ctx: Context) {
        val files = dir(ctx).listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.drop(MAX_FILES).forEach { it.delete() }
    }

    private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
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
