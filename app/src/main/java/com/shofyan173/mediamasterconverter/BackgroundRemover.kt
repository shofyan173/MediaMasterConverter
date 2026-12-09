package com.shofyan173.mediamasterconverter

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import java.nio.ByteOrder

object BackgroundRemover {
    /**
     * Offline person cut-out. This model is optimized for people, not arbitrary objects.
     * Call from a worker thread because Tasks.await blocks until inference completes.
     */
    fun removePersonBackground(source: Bitmap): Bitmap {
        require(source.width >= 256 && source.height >= 256) {
            "Foto terlalu kecil. Minimal 256 x 256 piksel."
        }
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .build()
        val segmenter = Segmentation.getClient(options)
        try {
            val mask = Tasks.await(segmenter.process(InputImage.fromBitmap(source, 0)))
            val maskBuffer = mask.buffer
                .duplicate()
                .order(ByteOrder.nativeOrder())
            val maskWidth = mask.width
            val maskHeight = mask.height
            val alphaValues = IntArray(maskWidth * maskHeight)
            for (i in alphaValues.indices) {
                val confidence = maskBuffer.getFloat().coerceIn(0f, 1f)
                // Keep a soft edge instead of a harsh binary cut-out.
                alphaValues[i] = (confidence * 255f).toInt()
            }

            val pixels = IntArray(source.width * source.height)
            source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
            for (y in 0 until source.height) {
                val maskY = (y.toLong() * maskHeight / source.height).toInt().coerceIn(0, maskHeight - 1)
                for (x in 0 until source.width) {
                    val maskX = (x.toLong() * maskWidth / source.width).toInt().coerceIn(0, maskWidth - 1)
                    val index = y * source.width + x
                    val original = pixels[index]
                    val alpha = alphaValues[maskY * maskWidth + maskX]
                    pixels[index] = (alpha shl 24) or (original and 0x00FFFFFF)
                }
            }
            return Bitmap.createBitmap(pixels, source.width, source.height, Bitmap.Config.ARGB_8888)
        } finally {
            segmenter.close()
        }
    }
}
