package com.courier.delivery.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * Photos of parcels ("find it again in the van"). They live in the app's private folder,
 * NOT in the phone gallery, and are removed once the order is done.
 * Completely separate from the label scanner (OCR), which never saves anything.
 */
object PackagePhotos {
    private const val MAX_SIDE = 1280

    private fun dir(context: Context): File = File(context.filesDir, "package_photos").apply { mkdirs() }

    /** Shrinks to at most 1280 px, rotates upright and saves as JPEG. Returns the file path. */
    fun save(context: Context, bitmap: Bitmap, rotationDegrees: Int): String? {
        return try {
            val scale = MAX_SIDE.toFloat() / max(bitmap.width, bitmap.height)
            val small = if (scale < 1f) {
                Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
            } else bitmap
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            val upright = Bitmap.createBitmap(small, 0, 0, small.width, small.height, matrix, true)
            val file = File(dir(context), "p_${System.currentTimeMillis()}_${(0..9999).random()}.jpg")
            FileOutputStream(file).use { upright.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            file.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    fun delete(path: String?) {
        if (path != null) runCatching { File(path).delete() }
    }

    /** Deletes every photo that no order (or undo-able order) refers to any more. */
    fun purge(context: Context, keep: Set<String>) {
        dir(context).listFiles()?.forEach { if (it.absolutePath !in keep) it.delete() }
    }

    /** Small decoded copy for thumbnails and the viewer. */
    fun decode(path: String, maxSide: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (e: Exception) {
            null
        }
    }
}
