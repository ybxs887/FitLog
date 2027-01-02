package com.personal.fitlog.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream

/**
 * V2.19.x: prepares user-picked screenshots for feedback attachments.
 * Decodes with down-sampling + EXIF rotation, scales to max 1280px, re-encodes JPEG (stripping location/EXIF metadata)
 * and returns a data URL small enough for the gateway limits (<= 3 images, <= ~2MB each decoded).
 */
object FeedbackImagePrep {
    const val MAX_IMAGES = 3
    private const val MAX_DIMENSION = 1280
    private const val MAX_DATA_URL_CHARS = 2_400_000

    data class Prepared(val dataUrl: String, val thumbnail: Bitmap, val byteCount: Int)

    fun prepare(context: Context, uri: Uri): Prepared? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > MAX_DIMENSION * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null

        var rotation = 0f
        runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                rotation = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        }
        var bmp = raw
        if (rotation != 0f) {
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation) }, true)
            if (rotated !== bmp) { bmp.recycle(); bmp = rotated }
        }
        val maxSide = maxOf(bmp.width, bmp.height)
        if (maxSide > MAX_DIMENSION) {
            val scale = MAX_DIMENSION.toFloat() / maxSide
            val scaled = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postScale(scale, scale) }, true)
            if (scaled !== bmp) { bmp.recycle(); bmp = scaled }
        }

        // Try quality steps, then shrink dimension, until the data URL fits comfortably under the gateway limit.
        var quality = 78
        var encoded: ByteArray? = null
        while (quality >= 45) {
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            val bytes = baos.toByteArray()
            if (Base64.encodeToString(bytes, Base64.NO_WRAP).length + 32 <= MAX_DATA_URL_CHARS) { encoded = bytes; break }
            quality -= 11
        }
        if (encoded == null) {
            val scale = 0.75f
            val smaller = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postScale(scale, scale) }, true)
            val baos = ByteArrayOutputStream()
            smaller.compress(Bitmap.CompressFormat.JPEG, 60, baos)
            if (smaller !== bmp) { smaller.recycle() }
            val bytes = baos.toByteArray()
            if (Base64.encodeToString(bytes, Base64.NO_WRAP).length + 32 <= MAX_DATA_URL_CHARS) encoded = bytes
        }
        val bytes = encoded ?: run { bmp.recycle(); return null }
        val dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        val thumb = Bitmap.createScaledBitmap(bmp, 144, (144f * bmp.height / bmp.width).toInt().coerceAtLeast(1), true)
        bmp.recycle()
        return Prepared(dataUrl, thumb, bytes.size)
    }
}
