package com.instaprep.app.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Recipe photos are stored in app storage as WebP, at most 1600 px on the long side.
 * Incoming files are checked by their signature (not just the declared type), SVG is never accepted,
 * oversized images are refused, and re-encoding strips metadata such as GPS location.
 */
object ImageStore {
    private const val MAX_DOWNLOAD = 10 * 1024 * 1024
    private const val MAX_SIDE = 1600
    private const val MAX_PIXELS = 40_000_000L

    fun dir(context: Context): File = File(context.filesDir, "images").apply { mkdirs() }

    fun file(context: Context, name: String): File = File(dir(context), name)

    /** Downloads an image from the web through [SafeFetcher]. Returns the stored file name. */
    fun importFromUrl(context: Context, url: String): String {
        val response = SafeFetcher.fetch(
            url = url,
            maxBytes = MAX_DOWNLOAD,
            accept = "image/webp,image/jpeg,image/png,image/gif;q=0.8",
            isAllowedType = { it.startsWith("image/") && !it.contains("svg") },
        )
        return store(context, response.body)
    }

    /** Copies a photo the user picked (gallery or camera). Returns the stored file name. */
    fun importFromUri(context: Context, uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val data = input.readBytes()
            if (data.size > 4 * MAX_DOWNLOAD) throw IllegalArgumentException("That photo is too large.")
            data
        } ?: throw IllegalArgumentException("Couldn't open that photo.")
        return store(context, bytes)
    }

    fun store(context: Context, bytes: ByteArray): String {
        if (!hasImageSignature(bytes)) throw IllegalArgumentException("That file isn't a supported image.")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) throw IllegalArgumentException("That image couldn't be read.")
        if (w.toLong() * h > MAX_PIXELS || max(w, h) > 12_000) throw IllegalArgumentException("That image is too large.")

        var sample = 1
        while (max(w, h) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IllegalArgumentException("That image couldn't be read.")
        val scale = MAX_SIDE.toFloat() / max(decoded.width, decoded.height)
        val bitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).roundToInt(), (decoded.height * scale).roundToInt(), true)
                .also { if (it !== decoded) decoded.recycle() }
        } else decoded

        val name = "${UUID.randomUUID()}.webp"
        FileOutputStream(file(context, name)).use { out ->
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            bitmap.compress(format, 82, out)
        }
        bitmap.recycle()
        return name
    }

    fun delete(context: Context, name: String?) {
        if (name.isNullOrBlank()) return
        runCatching { file(context, name).delete() }
    }

    /** Loads a stored image scaled down to about [maxSize] px, for display. */
    fun load(context: Context, name: String, maxSize: Int): ImageBitmap? {
        val f = file(context, name)
        if (!f.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }

    fun hasImageSignature(b: ByteArray): Boolean {
        if (b.size < 12) return false
        fun at(i: Int) = b[i].toInt() and 0xFF
        val jpeg = at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF
        val png = at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47
        val gif = at(0) == 0x47 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x38
        val webp = at(0) == 0x52 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x46 &&
            at(8) == 0x57 && at(9) == 0x45 && at(10) == 0x42 && at(11) == 0x50
        return jpeg || png || gif || webp
    }
}
