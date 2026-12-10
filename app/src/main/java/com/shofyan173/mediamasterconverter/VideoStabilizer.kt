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
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.MatOfFloat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.imgproc.Imgproc
import org.opencv.video.Video
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

/**
 * Offline camera-motion estimator. Tracks background features at 10 fps, rejects
 * inconsistent optical-flow vectors with RANSAC, then smooths the camera path.
 * The final transform is expressed in Media3 normalized-device coordinates.
 */
@UnstableApi
class VideoStabilizer(private val context: Context) {
    private data class Motion(val timeUs: Long, val x: Double, val y: Double, val angle: Double)

    fun analyze(uri: Uri, onProgress: (Int) -> Unit = {}): MatrixTransformation {
        check(OpenCVLoader.initLocal()) { "OpenCV gagal dimuat pada perangkat ini." }
        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<Pair<Long, Mat>>()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(1L) ?: error("Durasi video tidak terbaca.")
            // 100 ms sampling captures much more handheld motion than the previous 180 ms.
            val intervalUs = 100_000L
            val count = min(600, max(2, ((durationMs * 1000L) / intervalUs).toInt() + 1))
            for (i in 0 until count) {
                val timeUs = min(durationMs * 1000L, i * intervalUs)
                val bitmap = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: continue
                val gray = bitmapToGray(bitmap)
                bitmap.recycle()
                if (frames.isEmpty() || timeUs > frames.last().first) frames.add(timeUs to gray)
                else gray.release()
                onProgress((i + 1) * 30 / count)
            }
        } finally {
            retriever.release()
        }

        try {
            require(frames.size >= 2) { "Video terlalu pendek atau frame tidak dapat dibaca." }
            val path = ArrayList<Motion>(frames.size)
            var cameraX = 0.0
            var cameraY = 0.0
            var cameraAngle = 0.0
            path.add(Motion(frames[0].first, 0.0, 0.0, 0.0))

            for (i in 1 until frames.size) {
                val previous = frames[i - 1].second
                val current = frames[i].second
                val detected = MatOfPoint()
                // Avoid the outer border, where moving edges and crop artifacts dominate.
                val mask = Mat.zeros(previous.rows(), previous.cols(), CvType.CV_8UC1)
                Imgproc.rectangle(
                    mask,
                    org.opencv.core.Point(previous.cols() * 0.10, previous.rows() * 0.10),
                    org.opencv.core.Point(previous.cols() * 0.90, previous.rows() * 0.90),
                    org.opencv.core.Scalar(255.0), -1
                )
                Imgproc.goodFeaturesToTrack(previous, detected, 350, 0.008, 6.0, mask)
                val p0 = MatOfPoint2f(*detected.toArray())
                val p1 = MatOfPoint2f()
                val status = MatOfByte()
                val errors = MatOfFloat()
                Video.calcOpticalFlowPyrLK(previous, current, p0, p1, status, errors)

                val oldPoints = p0.toArray()
                val newPoints = p1.toArray()
                val flags = status.toArray()
                val from = ArrayList<Point>()
                val to = ArrayList<Point>()
                for (j in flags.indices) {
                    if (flags[j].toInt() == 1 && j < oldPoints.size && j < newPoints.size) {
                        val e = errors.toArray().getOrNull(j) ?: Float.MAX_VALUE
                        if (e < 24f) {
                            from.add(oldPoints[j])
                            to.add(newPoints[j])
                        }
                    }
                }

                if (from.size >= 12) {
                    val sourcePoints = MatOfPoint2f(*from.toTypedArray())
                    val targetPoints = MatOfPoint2f(*to.toTypedArray())
                    val inlierMask = Mat()
                    val affine = Calib3d.estimateAffinePartial2D(
                        sourcePoints, targetPoints, inlierMask,
                        Calib3d.RANSAC, 2.5, 1500, 0.995, 10
                    )
                    val inliers = if (!inlierMask.empty()) Core.countNonZero(inlierMask) else 0
                    if (!affine.empty() && affine.rows() == 2 && affine.cols() == 3 &&
                        inliers >= 10 && inliers.toDouble() / from.size >= 0.25) {
                        val dx = affine.get(0, 2)[0]
                        val dy = affine.get(1, 2)[0]
                        val angle = atan2(affine.get(1, 0)[0], affine.get(0, 0)[0])
                        // Ignore implausible jumps caused by a scene cut or tracking failure.
                        if (abs(dx) < 45.0 && abs(dy) < 45.0 && abs(angle) < 0.20) {
                            cameraX += dx
                            cameraY += dy
                            cameraAngle += angle
                        }
                    }
                    sourcePoints.release()
                    targetPoints.release()
                    inlierMask.release()
                    affine.release()
                }

                detected.release(); mask.release(); p0.release(); p1.release()
                status.release(); errors.release()
                path.add(Motion(frames[i].first, cameraX, cameraY, cameraAngle))
                onProgress(30 + i * 45 / (frames.size - 1))
            }

            // Smooth the accumulated camera trajectory with a wider temporal window.
            val radius = 9
            val smoothed = path.mapIndexed { index, motion ->
                val start = max(0, index - radius)
                val end = min(path.lastIndex, index + radius)
                val window = path.subList(start, end + 1)
                Motion(
                    motion.timeUs,
                    window.map { it.x }.average(),
                    window.map { it.y }.average(),
                    window.map { it.angle }.average()
                )
            }

            val frameWidth = frames.first().second.cols().toDouble()
            val frameHeight = frames.first().second.rows().toDouble()
            val times = path.map { it.timeUs }.toLongArray()
            val corrections = path.indices.map { i ->
                // Motion in image pixels -> Media3 normalized-device coordinates (-1..1).
                val tx = ((smoothed[i].x - path[i].x) * 2.0 / frameWidth).coerceIn(-0.12, 0.12)
                val ty = ((path[i].y - smoothed[i].y) * 2.0 / frameHeight).coerceIn(-0.12, 0.12)
                val angle = (smoothed[i].angle - path[i].angle).coerceIn(-0.08, 0.08)
                floatArrayOf(tx.toFloat(), ty.toFloat(), angle.toFloat())
            }
            frames.forEach { it.second.release() }
            onProgress(80)

            return MatrixTransformation { presentationTimeUs ->
                val index = times.binarySearch(presentationTimeUs).let {
                    if (it >= 0) it else (-it - 1).coerceIn(0, times.lastIndex)
                }
                val correction = corrections[index]
                // 1.15x crop provides room for translation and small rotations.
                val scale = 1.15f
                val rotation = correction[2]
                Matrix().apply {
                    setValues(floatArrayOf(
                        scale * kotlin.math.cos(rotation), -scale * kotlin.math.sin(rotation), correction[0],
                        scale * kotlin.math.sin(rotation),  scale * kotlin.math.cos(rotation), correction[1],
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
