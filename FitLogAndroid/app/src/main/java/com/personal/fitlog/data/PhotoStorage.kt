package com.personal.fitlog.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object PhotoStorage {

    fun photosDir(context: Context): File = File(context.filesDir, "photos").apply { mkdirs() }

    fun fileFor(context: Context, photoName: String): File? {
        if (photoName.isBlank()) return null
        if (photoName.startsWith("content://") || photoName.startsWith("file://")) {
            return null
        }
        val safe = BackupManager.safeFileName(photoName)
        val f = File(photosDir(context), safe)
        return if (f.exists()) f else null
    }

    /** 仅读取图片宽高比（不整张解码），用于全屏看图时按真实内容边界限制平移范围，避免拖出黑边。 */
    fun photoAspectRatio(context: Context, photoName: String): Float? {
        val f = fileFor(context, photoName) ?: return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth.toFloat() / opts.outHeight.toFloat() else null
        }.getOrNull()
    }

    /** Copies & compresses an image Uri into private app storage (EXIF orientation corrected, location metadata stripped). */
    fun importImage(context: Context, uri: Uri, maxDimension: Int = 1280, quality: Int = 85): String {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IllegalArgumentException("无法解码所选图片")

        // Read EXIF orientation
        var rotationDegrees = 0f
        runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                rotationDegrees = when (orientation) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        }

        var bmp = raw
        if (rotationDegrees != 0f) {
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotationDegrees) }, true)
            if (rotated !== bmp) { bmp.recycle(); bmp = rotated }
        }
        val maxSide = maxOf(bmp.width, bmp.height)
        if (maxSide > maxDimension) {
            val scale = maxDimension.toFloat() / maxSide
            val scaled = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postScale(scale, scale) }, true)
            if (scaled !== bmp) { bmp.recycle(); bmp = scaled }
        }

        val name = "img_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
        val outFile = File(photosDir(context), name)
        FileOutputStream(outFile).use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, fos)
            fos.flush()
        }
        return name
    }

    /** Saves raw compressed camera JPEG bytes from cache Uri into private photos. */
    fun importFromCacheFile(context: Context, cacheFile: File, maxDimension: Int = 1280): String {
        val uri = Uri.fromFile(cacheFile)
        // Decode directly from file path for camera temp files
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(cacheFile.absolutePath, opts)
        val sample = calculateInSampleSize(opts.outWidth, opts.outHeight, maxDimension)
        val raw = BitmapFactory.decodeFile(cacheFile.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IllegalArgumentException("相机照片解码失败")
        var bmp = raw
        runCatching {
            val exif = ExifInterface(cacheFile.absolutePath)
            val rot = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (rot != 0f) {
                bmp = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(rot) }, true)
            }
        }
        val name = "cam_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
        val outFile = File(photosDir(context), name)
        FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        cacheFile.delete()
        return name
    }

    fun deletePhotos(context: Context, names: List<String>) {
        for (n in names) {
            runCatching { File(photosDir(context), BackupManager.safeFileName(n)).delete() }
        }
    }

    fun decodeBitmap(context: Context, photoName: String): Bitmap? {
        // Support content:// URIs (e.g. custom media if ever stored here)
        if (photoName.startsWith("content://")) {
            return runCatching { context.contentResolver.openInputStream(Uri.parse(photoName))?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
        }
        val f = fileFor(context, photoName) ?: return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }

    fun readBitmapBytes(context: Context, photoName: String): ByteArray? {
        val f = fileFor(context, photoName) ?: return null
        return runCatching { f.readBytes() }.getOrNull()
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqSize: Int): Int {
        var inSampleSize = 1
        val maxSide = maxOf(width, height)
        if (maxSide > reqSize) {
            while (maxSide / (inSampleSize * 2) >= reqSize) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
