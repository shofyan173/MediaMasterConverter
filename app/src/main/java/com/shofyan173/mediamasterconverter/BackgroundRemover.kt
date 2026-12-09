package com.shofyan173.mediamasterconverter

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.nio.ByteOrder

object BackgroundRemover {
    /**
     * General foreground subject segmentation (people, pets and objects).
     * ML Kit downloads its model through Google Play services on first use.
     * Call from a worker thread because Tasks.await blocks until inference completes.
     */
    fun removeSubjectBackground(source: Bitmap): Bitmap {
        require(source.width >= 512 && source.height >= 512) {
            "Resolusi foto minimal 512 x 512 piksel untuk hasil segmentasi yang lebih baik."
        }
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        val segmenter = SubjectSegmentation.getClient(options)
        try {
            val result = Tasks.await(segmenter.process(InputImage.fromBitmap(source, 0)))
            val maskBuffer = result.foregroundConfidenceMask
                ?: throw IllegalStateException("Model AI belum siap. Pastikan internet aktif untuk mengunduh model, lalu coba lagi.")
            val maskWidth = source.width
            val maskHeight = source.height
            val alphaValues = IntArray(maskWidth * maskHeight)
            val mask = maskBuffer.duplicate()
            for (i in alphaValues.indices) {
                val confidence = if (mask.hasRemaining()) mask.get().coerceIn(0f, 1f) else 0f
                // Smooth alpha edge; weak foreground confidence becomes transparent.
                val refined = ((confidence - 0.12f) / 0.78f).coerceIn(0f, 1f)
                alphaValues[i] = (refined * 255f).toInt()
            }
            val pixels = IntArray(source.width * source.height)
            source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
            for (i in pixels.indices) {
                pixels[i] = (alphaValues[i] shl 24) or (pixels[i] and 0x00FFFFFF)
            }
            return Bitmap.createBitmap(pixels, source.width, source.height, Bitmap.Config.ARGB_8888)
        } finally {
            segmenter.close()
        }
    }
}
