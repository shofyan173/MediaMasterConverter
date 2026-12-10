package com.shofyan173.mediamasterconverter

import android.content.Context
import android.net.Uri
import android.media.MediaMetadataRetriever
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Offline multi-container video transcoder.
 * Inputs are staged into app cache so SAF content:// URIs and filenames with spaces
 * are handled consistently by FFmpeg.
 */
class FfmpegVideoConverter(
    context: Context,
    private val onProgress: (Int) -> Unit,
    private val onComplete: (File) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var session: FFmpegSession? = null
    @Volatile private var cancelled = false

    fun convert(source: Uri, destination: File, format: String) {
        worker.execute {
            var stagedInput: File? = null
            try {
                cancelled = false
                stagedInput = File(appContext.cacheDir, "mmc_input_${System.nanoTime()}.media")
                appContext.contentResolver.openInputStream(source)?.use { input ->
                    stagedInput.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalArgumentException("Video sumber tidak dapat dibaca.")

                val durationMs = readDuration(source).coerceAtLeast(1L)
                destination.parentFile?.mkdirs()
                destination.delete()
                val args = command(stagedInput, destination, format)
                session = FFmpegKit.executeAsync(
                    args,
                    { completed ->
                        stagedInput?.delete()
                        if (cancelled) {
                            destination.delete()
                            return@executeAsync
                        }
                        if (ReturnCode.isSuccess(completed.returnCode)) {
                            onProgress(100)
                            onComplete(destination)
                        } else {
                            destination.delete()
                            val detail = completed.failStackTrace
                                ?: completed.allLogsAsString
                                ?: "FFmpeg gagal mengonversi video (kode ${completed.returnCode})."
                            onError(detail.takeLast(1200))
                        }
                    },
                    { log -> android.util.Log.d("MMC-FFmpeg", log.message ?: "") },
                    { statistics ->
                        val percent = ((statistics.time.toLong().coerceAtLeast(0L) * 100L) / durationMs)
                            .toInt().coerceIn(0, 99)
                        onProgress(percent)
                    }
                )
            } catch (error: Exception) {
                stagedInput?.delete()
                destination.delete()
                onError(error.message ?: "Gagal menyiapkan video untuk konversi.")
            }
        }
    }

    private fun readDuration(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 1L
        } catch (_: Exception) {
            1L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun command(input: File, output: File, requestedFormat: String): String {
        val format = requestedFormat.uppercase(Locale.US)
        val inputPath = quote(input.absolutePath)
        val outputPath = quote(output.absolutePath)
        val common = "-y -hide_banner -i $inputPath -map 0:v:0 -map 0:a? -map_metadata 0 -sn "

        val encoding = when (format) {
            "3GP" -> "-c:v mpeg4 -b:v 1200k -pix_fmt yuv420p -c:a aac -b:a 96k -ar 44100 -ac 2 -f 3gp"
            "AVI" -> "-c:v mpeg4 -q:v 4 -pix_fmt yuv420p -c:a pcm_s16le -f avi"
            "MKV" -> "-c:v h264_mediacodec -b:v 1800k -pix_fmt yuv420p -c:a aac -b:a 128k -f matroska"
            "WEBM" -> "-c:v libvpx-vp9 -deadline realtime -cpu-used 5 -b:v 0 -crf 32 -pix_fmt yuv420p -c:a libopus -b:a 96k -f webm"
            else -> "-c:v h264_mediacodec -b:v 1800k -pix_fmt yuv420p -c:a aac -b:a 128k -movflags +faststart -f mp4"
        }
        return "$common $encoding $outputPath"
    }

    private fun quote(path: String): String = "'" + path.replace("'", "'\\''") + "'"

    fun cancel() {
        cancelled = true
        session?.sessionId?.let { FFmpegKit.cancel(it) }
    }
}
