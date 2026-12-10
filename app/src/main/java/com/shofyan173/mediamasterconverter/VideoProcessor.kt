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
import androidx.media3.transformer.Effects
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.Presentation
import androidx.media3.effect.MatrixTransformation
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

    fun convertToMp4(
        source: Uri,
        destination: File,
        targetVideoBitrate: Int? = null,
        maxHeight: Int? = null
    ) {
        val effects = maxHeight?.let {
            Effects(emptyList(), listOf(Presentation.createForHeight(it)))
        }
        startExport(source, destination, targetVideoBitrate, effects)
    }

    fun stabilizeToMp4(source: Uri, destination: File) {
        Thread {
            try {
                onProgress(2)
                val stabilization = VideoStabilizer(appContext).analyze(source) { percent ->
                    progressHandler.post { onProgress(percent.coerceIn(0, 90)) }
                }
                progressHandler.post {
                    startExport(source, destination, null, Effects(emptyList(), listOf(stabilization)))
                }
            } catch (error: Exception) {
                destination.delete()
                progressHandler.post {
                    onError(error.message ?: "Analisis stabilisasi video gagal.")
                }
            }
        }.start()
    }

    /**
     * Conservative offline enhancement. This applies a very mild color/contrast correction;
     * it does not invent missing detail or claim AI upscaling/sharpening.
     */
    fun enhanceOfflineToMp4(source: Uri, destination: File) {
        val effects = Effects(
            emptyList(),
            listOf(Brightness(0.015f), Contrast(0.08f))
        )
        startExport(source, destination, null, effects)
    }

    private fun startExport(
        source: Uri,
        destination: File,
        targetVideoBitrate: Int?,
        effects: Effects?
    ) {
        val itemBuilder = EditedMediaItem.Builder(MediaItem.fromUri(source))
        if (effects != null) itemBuilder.setEffects(effects)
        val editedItem = itemBuilder.build()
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
