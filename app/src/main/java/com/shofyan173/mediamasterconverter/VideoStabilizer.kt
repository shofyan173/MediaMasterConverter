package com.shofyan173.mediamasterconverter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import org.opencv.android.OpenCVLoader
import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.MatOfFloat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.imgproc.Imgproc
import org.opencv.video.Video
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

/**
 * Estimates camera movement from sampled frames and creates a smoothed inverse path.
 * Sampling is deliberately low-resolution and bounded to keep memory/CPU use reasonable.
 */
@UnstableApi
class VideoStabilizer(private val context: Context) {
    data class Motion(val timeUs: Long, val x: Double, val y: Double, val angle: Double)

    fun analyze(uri: Uri, onProgress: (Int) -> Unit = {}): MatrixTransformation {
        check(OpenCVLoader.initLocal()) { "OpenCV gagal dimuat pada perangkat ini." }
        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<Pair<Long, Mat>>()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(1L) ?: error("Durasi video tidak terbaca.")
            val intervalUs = 180_000L
            val count = min(300, max(2, ((durationMs * 1000L) / intervalUs).toInt() + 1))
            for (i in 0 until count) {
                val timeUs = min(durationMs * 1000L, i * intervalUs)
                val bitmap = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: continue
                val gray = bitmapToGray(bitmap)
                bitmap.recycle()
                if (frames.isEmpty() || timeUs > frames.last().first) frames.add(timeUs to gray) else gray.release()
                onProgress((i + 1) * 35 / count)
            }
        } finally {
            retriever.release()
        }
        try {
            require(frames.size >= 2) { "Video terlalu pendek atau frame tidak dapat dibaca." }
            val motions = mutableListOf<Motion>()
            var totalX = 0.0
            var totalY = 0.0
            var totalAngle = 0.0
            motions.add(Motion(frames.first().first, 0.0, 0.0, 0.0))
            for (i in 1 until frames.size) {
                val previous = frames[i - 1].second
                val current = frames[i].second
                val previousPoints = MatOfPoint()
                Imgproc.goodFeaturesToTrack(previous, previousPoints, 240, 0.01, 8.0)
                val p0 = MatOfPoint2f(*previousPoints.toArray())
                val p1 = MatOfPoint2f()
                val status = MatOfByte()
                val error = MatOfFloat()
                Video.calcOpticalFlowPyrLK(previous, current, p0, p1, status, error)
                val oldPts = p0.toArray()
                val newPts = p1.toArray()
                val flags = status.toArray()
                val from = mutableListOf<Point>()
                val to = mutableListOf<Point>()
                for (j in flags.indices) if (flags[j].toInt() == 1 && j < oldPts.size && j < newPts.size) {
                    from.add(oldPts[j]); to.add(newPts[j])
                }
                if (from.size >= 8) {
                    val affine = Calib3d.estimateAffinePartial2D(
                        MatOfPoint2f(*from.toTypedArray()), MatOfPoint2f(*to.toTypedArray())
                    )
                    if (!affine.empty() && affine.rows() >= 2 && affine.cols() >= 3) {
                        val dx = affine.get(0, 2)[0]
                        val dy = affine.get(1, 2)[0]
                        val angle = atan2(affine.get(1, 0)[0], affine.get(0, 0)[0])
                        totalX += dx
                        totalY += dy
                        totalAngle += angle
                    }
                    affine.release()
                }
                previousPoints.release(); p0.release(); p1.release(); status.release(); error.release()
                motions.add(Motion(frames[i].first, totalX, totalY, totalAngle))
                onProgress(35 + i * 45 / (frames.size - 1))
            }
            val radius = 12
            val smoothed = motions.mapIndexed { index, motion ->
                val start = max(0, index - radius)
                val end = min(motions.lastIndex, index + radius)
                val window = motions.subList(start, end + 1)
                Motion(motion.timeUs,
                    window.map { it.x }.average(),
                    window.map { it.y }.average(),
                    window.map { it.angle }.average())
            }
            val width = frames.first().second.cols().toFloat()
            val height = frames.first().second.rows().toFloat()
            val times = motions.map { it.timeUs }.toLongArray()
            val correction = motions.indices.map { i ->
                floatArrayOf(
                    ((smoothed[i].x - motions[i].x) * 2.0 / width).toFloat(),
                    ((motions[i].y - smoothed[i].y) * 2.0 / height).toFloat(),
                    Math.toDegrees(smoothed[i].angle - motions[i].angle).toFloat()
                )
            }
            frames.forEach { it.second.release() }
            onProgress(85)
            return MatrixTransformation { presentationTimeUs ->
                val index = times.binarySearch(presentationTimeUs).let { if (it >= 0) it else (-it - 1).coerceIn(0, times.lastIndex) }
                val c = correction[index]
                Matrix().apply {
                    setValues(floatArrayOf(
                        1.08f, -Math.toRadians(c[2].toDouble()).toFloat(), c[0],
                        Math.toRadians(c[2].toDouble()).toFloat(), 1.08f, c[1],
                        0f, 0f, 1f
                    ))
                }
            }
        } catch (t: Throwable) {
            frames.forEach { it.second.release() }
            throw t
        }
    }

    private fun bitmapToGray(bitmap: Bitmap): Mat {
        val width = 320
        val height = max(1, (bitmap.height.toFloat() * width / bitmap.width).toInt())
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        scaled.recycle()
        val gray = ByteArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 255
            val g = (c shr 8) and 255
            val b = c and 255
            gray[i] = ((r * 77 + g * 150 + b * 29) shr 8).toByte()
        }
        return Mat(height, width, CvType.CV_8UC1).apply { put(0, 0, gray) }
    }
}