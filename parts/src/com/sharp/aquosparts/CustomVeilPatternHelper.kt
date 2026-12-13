package com.sharp.aquosparts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import java.io.File
import java.io.FileOutputStream

/**
 * Converts any user-picked image into a native 270x570 (1/4 of 1080x2280) Sharp NM2
 * VeilView pattern PNG stored in device-protected storage so it works even on lockscreen.
 *
 * - Small tileable images (<= 200x200) are tiled seamlessly across 270x570.
 * - Normal images/wallpapers/logos are center-cropped proportionally into 270x570.
 * - Transparent PNGs are composited on white for crisp silhouettes.
 * - Per-channel 5th..95th percentile contrast normalization ensures dark or pastel images
 *   encode clearly through the 1-bit-per-channel NM2 phase encoder without noisy dithering.
 */
object CustomVeilPatternHelper {
    private const val TAG = "AquosCustomVeil"
    const val TARGET_W = 270
    const val TARGET_H = 570
    private const val TILE_MAX_DIM = 200
    private const val MAX_DECODE_DIM = 1600

    fun importFromUri(context: Context, uri: Uri): Pair<Boolean, String> {
        val displayName = queryDisplayName(context, uri)
        var decoded: Bitmap? = null
        var composed: Bitmap? = null
        return try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                val sz = info.size
                val maxSide = maxOf(sz.width, sz.height)
                if (maxSide > MAX_DECODE_DIM) {
                    val scale = MAX_DECODE_DIM.toFloat() / maxSide.toFloat()
                    decoder.setTargetSize(
                        (sz.width * scale).toInt().coerceAtLeast(1),
                        (sz.height * scale).toInt().coerceAtLeast(1)
                    )
                }
            }

            composed = Bitmap.createBitmap(TARGET_W, TARGET_H, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(composed)
            // Composite transparent PNGs onto white for clear foreground/background contrast
            canvas.drawColor(Color.WHITE)

            if (decoded.width <= TILE_MAX_DIM && decoded.height <= TILE_MAX_DIM) {
                val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    shader = BitmapShader(decoded, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                }
                canvas.drawRect(0f, 0f, TARGET_W.toFloat(), TARGET_H.toFloat(), paint)
            } else {
                val scale = maxOf(
                    TARGET_W.toFloat() / decoded.width.toFloat(),
                    TARGET_H.toFloat() / decoded.height.toFloat()
                )
                val dx = (TARGET_W - decoded.width * scale) * 0.5f
                val dy = (TARGET_H - decoded.height * scale) * 0.5f
                val matrix = Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(dx, dy)
                }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(decoded, matrix, paint)
            }

            normalizeContrastForNm2(composed)

            val outFile = AquosPrefs.customVeilPatternFile(context)
            outFile.parentFile?.mkdirs()
            val tmpFile = File(outFile.parentFile, "${outFile.name}.tmp")
            FileOutputStream(tmpFile).use { fos ->
                if (!composed.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                    throw IllegalStateException("PNG compress returned false")
                }
                fos.fd.sync()
            }
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }

            AquosPrefs.bumpCustomVeilVersion(context, displayName)
            Log.i(TAG, "Saved custom VeilView pattern (${decoded.width}x${decoded.height} -> ${TARGET_W}x${TARGET_H}): $displayName")
            true to displayName
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to import custom VeilView pattern from $uri", t)
            false to displayName
        } finally {
            decoded?.recycle()
            composed?.recycle()
        }
    }

    private fun normalizeContrastForNm2(bmp: Bitmap) {
        val w = bmp.width
        val h = bmp.height
        val total = w * h
        val pixels = IntArray(total)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        val histR = IntArray(256)
        val histG = IntArray(256)
        val histB = IntArray(256)
        for (px in pixels) {
            histR[(px shr 16) and 0xFF]++
            histG[(px shr 8) and 0xFF]++
            histB[px and 0xFF]++
        }

        val (loR, hiR) = percentileRange(histR, total)
        val (loG, hiG) = percentileRange(histG, total)
        val (loB, hiB) = percentileRange(histB, total)

        for (i in 0 until total) {
            val px = pixels[i]
            val r = stretch((px shr 16) and 0xFF, loR, hiR)
            val g = stretch((px shr 8) and 0xFF, loG, hiG)
            val b = stretch(px and 0xFF, loB, hiB)
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun percentileRange(hist: IntArray, total: Int): Pair<Int, Int> {
        val loTarget = (total * 0.05).toInt()
        val hiTarget = (total * 0.95).toInt()
        var acc = 0
        var lo = 0
        var hi = 255
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= loTarget) {
                lo = v
                break
            }
        }
        acc = 0
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= hiTarget) {
                hi = v
                break
            }
        }
        return if (hi - lo < 16) (0 to 255) else (lo to hi)
    }

    private fun stretch(v: Int, lo: Int, hi: Int): Int {
        if (hi <= lo) return v
        return (((v - lo) * 255) / (hi - lo)).coerceIn(0, 255)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val n = c.getString(idx)
                        if (!n.isNullOrBlank()) return n
                    }
                }
            }
        } catch (_: Throwable) {}
        return uri.lastPathSegment ?: "custom.png"
    }
}
