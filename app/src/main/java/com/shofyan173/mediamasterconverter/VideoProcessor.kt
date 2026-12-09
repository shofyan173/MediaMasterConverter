package com.shofyan173.mediamasterconverter

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File

@OptIn(UnstableApi::class)
class VideoProcessor(
    context: Context,
    private val onComplete: (File) -> Unit,
    private val onError: (String) -> Unit,
    private val onProgress: (Int) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val progressHandler = Handler(Looper.getMainLooper())
    private var transformer: Transformer? = null
    private var polling = false

    private val progressPoller = object : Runnable {
        override fun run() {
            val activeTransformer = transformer ?: return
            if (!polling) return
            val holder = ProgressHolder()
            val state = activeTransformer.getProgress(holder)
            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                onProgress(holder.progress.coerceIn(0, 100))
            }
            progressHandler.postDelayed(this, 250L)
        }
    }

    fun convertToMp4(source: Uri, destination: File, targetVideoBitrate: Int? = null) {
        val editedItem = EditedMediaItem.Builder(MediaItem.fromUri(source)).build()
        val builder = Transformer.Builder(appContext)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                    stopProgressPolling()
                    onProgress(100)
                    onComplete(destination)
                }

                override fun onError(
                    composition: androidx.media3.transformer.Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    stopProgressPolling()
                    destination.delete()
                    onError(exportException.message ?: "Video tidak dapat diproses pada perangkat ini.")
                }
            })
        if (targetVideoBitrate != null) {
            val encoderFactory = DefaultEncoderFactory.Builder(appContext)
                .setRequestedVideoEncoderSettings(
                    VideoEncoderSettings.Builder().setBitrate(targetVideoBitrate).build()
                )
                .build()
            builder.setEncoderFactory(encoderFactory)
        }
        transformer = builder.build()
        try {
            transformer?.start(editedItem, destination.absolutePath)
            polling = true
            progressHandler.removeCallbacks(progressPoller)
            progressHandler.post(progressPoller)
        } catch (error: Exception) {
            stopProgressPolling()
            destination.delete()
            onError(error.message ?: "Gagal memulai pemrosesan video.")
        }
    }

    private fun stopProgressPolling() {
        polling = false
        progressHandler.removeCallbacks(progressPoller)
    }

    fun cancel() {
        stopProgressPolling()
        transformer?.cancel()
    }
}
