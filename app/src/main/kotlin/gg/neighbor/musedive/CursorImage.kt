// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * The owner's custom cursor image, copied into app-private storage so the
 * accessibility service can draw it without holding a photo-picker grant.
 * Stored downscaled: the cursor is drawn at about 28dp, so a few hundred
 * pixels are plenty and decoding stays cheap.
 */
object CursorImage {
    private const val MAX_PX = 256

    private fun file(context: Context) = File(context.filesDir, "cursor-image.png")

    /** Copies [uri] into private storage. Returns the stored path, or null if it could not be read. */
    fun save(context: Context, uri: Uri): String? {
        val bitmap = decode(context, uri) ?: return null
        val target = file(context)
        val written = runCatching {
            FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.getOrDefault(false)
        bitmap.recycle()
        return if (written) target.absolutePath else null
    }

    fun clear(context: Context) {
        file(context).delete()
    }

    /** Loads the stored image, or null when unset or unreadable (the caller falls back to the arrow). */
    fun load(path: String?): Bitmap? {
        if (path == null) return null
        return runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_PX && bounds.outHeight / (sample * 2) >= MAX_PX) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }.getOrNull() ?: return null
        val scale = MAX_PX.toFloat() / maxOf(raw.width, raw.height)
        if (scale >= 1f) return raw
        val scaled = Bitmap.createScaledBitmap(
            raw,
            (raw.width * scale).toInt().coerceAtLeast(1),
            (raw.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== raw) raw.recycle()
        return scaled
    }
}
