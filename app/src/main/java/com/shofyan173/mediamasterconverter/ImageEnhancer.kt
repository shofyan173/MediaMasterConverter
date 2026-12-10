package com.shofyan173.mediamasterconverter

import android.graphics.Bitmap
import kotlin.math.roundToInt

/**
 * Offline, deterministic photo enhancement.
 * Applies mild contrast, brightness lift and an unsharp-mask style edge boost.
 * It does not use a cloud service or alter the source bitmap.
 */
object ImageEnhancer {
    fun enhance(source: Bitmap, strength: Int = 50): Bitmap {
        val amount = strength.coerceIn(0, 100) / 100f
        val width = source.width
        val height = source.height
        val input = IntArray(width * height)
        source.getPixels(input, 0, width, 0, 0, width, height)
        val output = input.copyOf()
        val contrast = 1f + amount * 0.28f
        val brightness = amount * 5f
        if (width >= 3 && height >= 3) {
            for (y in 1 until height - 1) {
                for (x in 1 until width - 1) {
                    val i = y * width + x
                    val center = input[i]
                    val up = input[i - width]
                    val down = input[i + width]
                    val left = input[i - 1]
                    val right = input[i + 1]
                    fun channel(shift: Int): Int {
                        val c = (center shr shift) and 255
                        val blur = (((up shr shift) and 255) + ((down shr shift) and 255) +
                            ((left shr shift) and 255) + ((right shr shift) and 255)) / 4f
                        val sharpened = c + (c - blur) * (amount * 0.55f)
                        return (((sharpened - 128f) * contrast) + 128f + brightness)
                            .roundToInt().coerceIn(0, 255)
                    }
                    output[i] = (center and -0x1000000) or
                        (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
                }
            }
        }
        for (i in output.indices) {
            if (i < width || i >= output.size - width || i % width == 0 || i % width == width - 1) {
                val c = input[i]
                fun adjust(shift: Int): Int = (((( ((c shr shift) and 255) - 128f) * contrast) + 128f + brightness)
                    .roundToInt().coerceIn(0, 255))
                output[i] = (c and -0x1000000) or (adjust(16) shl 16) or (adjust(8) shl 8) or adjust(0)
            }
        }
        return Bitmap.createBitmap(output, width, height, Bitmap.Config.ARGB_8888)
    }
}
