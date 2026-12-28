package com.instaprep.app.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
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
 * Recipe photos are stored in app storage as WebP, at most 1200 px on the long side: they're a
 * reminder of the dish, so a phone screen is the target, which keeps 100 photos around 10-15 MB.
 * Incoming files are checked by their signature (not just the declared type), SVG is never accepted,
 * oversized images are refused, and re-encoding strips metadata such as GPS location.
 */
object ImageStore {
    private const val MAX_DOWNLOAD = 10 * 1024 * 1024
    const val MAX_SIDE = 1200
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
        val bitmap = decodeForStorage(bytes)
        val name = "${UUID.randomUUID()}.webp"
        write(bitmap, file(context, name))
        return name
    }

    /** Checks, downsizes and upright-rotates an image (camera photos carry their rotation in EXIF). */
    private fun decodeForStorage(bytes: ByteArray): Bitmap {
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
        val scale = minOf(1f, MAX_SIDE.toFloat() / max(decoded.width, decoded.height))
        val matrix = Matrix()
        if (scale < 1f) matrix.postScale(scale, scale)
        when (exifOrientation(bytes)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        }
        if (matrix.isIdentity) return decoded
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            .also { if (it !== decoded) decoded.recycle() }
    }

    private fun exifOrientation(bytes: ByteArray): Int = runCatching {
        ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun write(bitmap: Bitmap, target: File) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            bitmap.compress(format, 80, out)
        }
        bitmap.recycle()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    /**
     * Housekeeping, run in the background at start-up: re-saves photos larger than [MAX_SIDE]
     * (from before 0.2.4) at the new size, deletes photo files no recipe uses (left by abandoned
     * edits), and clears old camera shots from the cache. Files from the last day are left alone
     * so a recipe being edited right now never loses its new photo.
     */
    fun tidy(context: Context, inUse: Set<String>, shrinkLarge: Boolean): Int {
        val dayAgo = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        var shrunk = 0
        dir(context).listFiles()?.forEach { f ->
            if (f.name.endsWith(".tmp")) { f.delete(); return@forEach }
            if (f.name !in inUse) {
                if (f.lastModified() < dayAgo) f.delete()
                return@forEach
            }
            if (shrinkLarge) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.path, bounds)
                if (max(bounds.outWidth, bounds.outHeight) > MAX_SIDE) {
                    runCatching { write(decodeForStorage(f.readBytes()), f) }.onSuccess { shrunk++ }
                }
            }
        }
        File(context.cacheDir, "images").listFiles()?.forEach { if (it.lastModified() < dayAgo) it.delete() }
        return shrunk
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
