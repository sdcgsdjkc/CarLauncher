package com.vladislav.carlauncher.ui

import android.graphics.Bitmap

/**
 * Fast stack blur on a Bitmap. Works on any API level.
 * Based on the algorithm by Mario Klingemann.
 */
fun blurBitmap(source: Bitmap, radius: Int = 20, downScale: Float = 0.2f): Bitmap {
    val w = (source.width * downScale).toInt().coerceAtLeast(1)
    val h = (source.height * downScale).toInt().coerceAtLeast(1)
    val input = Bitmap.createScaledBitmap(source, w, h, true)
    val bitmap = input.copy(Bitmap.Config.ARGB_8888, true)
    if (input !== source) input.recycle()
    stackBlur(bitmap, radius.coerceAtLeast(1))
    return bitmap
}

private fun stackBlur(bitmap: Bitmap, radius: Int) {
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

    val div = 2 * radius + 1
    val rSum = IntArray(w * h)
    val gSum = IntArray(w * h)
    val bSum = IntArray(w * h)

    // Horizontal pass
    for (y in 0 until h) {
        var r = 0; var g = 0; var b = 0
        // Init window
        for (i in -radius..radius) {
            val x = i.coerceIn(0, w - 1)
            val p = pixels[y * w + x]
            r += (p shr 16) and 0xFF
            g += (p shr 8) and 0xFF
            b += p and 0xFF
        }
        for (x in 0 until w) {
            rSum[y * w + x] = r / div
            gSum[y * w + x] = g / div
            bSum[y * w + x] = b / div
            val next = (x + radius + 1).coerceAtMost(w - 1)
            val prev = (x - radius).coerceAtLeast(0)
            val pAdd = pixels[y * w + next]
            val pSub = pixels[y * w + prev]
            r += ((pAdd shr 16) and 0xFF) - ((pSub shr 16) and 0xFF)
            g += ((pAdd shr 8) and 0xFF) - ((pSub shr 8) and 0xFF)
            b += (pAdd and 0xFF) - (pSub and 0xFF)
        }
    }

    // Vertical pass
    for (x in 0 until w) {
        var r = 0; var g = 0; var b = 0
        for (i in -radius..radius) {
            val y = i.coerceIn(0, h - 1)
            r += rSum[y * w + x]
            g += gSum[y * w + x]
            b += bSum[y * w + x]
        }
        for (y in 0 until h) {
            val px = (0xFF shl 24) or
                    ((r / div).coerceIn(0, 255) shl 16) or
                    ((g / div).coerceIn(0, 255) shl 8) or
                    (b / div).coerceIn(0, 255)
            pixels[y * w + x] = px
            val next = (y + radius + 1).coerceAtMost(h - 1)
            val prev = (y - radius).coerceAtLeast(0)
            r += rSum[next * w + x] - rSum[prev * w + x]
            g += gSum[next * w + x] - gSum[prev * w + x]
            b += bSum[next * w + x] - bSum[prev * w + x]
        }
    }

    bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
}
