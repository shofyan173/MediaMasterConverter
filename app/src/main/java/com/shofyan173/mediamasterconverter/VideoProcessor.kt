package com.shofyan173.mediamasterconverter

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File

@OptIn(UnstableApi::class)
class VideoProcessor(
    context: Context,
    private val onComplete: (File) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private var transformer: Transformer? = null

    fun convertToMp4(source: Uri, destination: File, targetVideoBitrate: Int? = null) {
        val editedItem = EditedMediaItem.Builder(MediaItem.fromUri(source)).build()
        val builder = Transformer.Builder(appContext)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                    onComplete(destination)
                }

                override fun onError(
                    composition: androidx.media3.transformer.Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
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
        } catch (error: Exception) {
            destination.delete()
            onError(error.message ?: "Gagal memulai pemrosesan video.")
        }
    }

    fun cancel() {
        transformer?.cancel()
    }
}
