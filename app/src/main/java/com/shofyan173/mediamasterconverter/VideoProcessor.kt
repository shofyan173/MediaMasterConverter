package com.shofyan173.mediamasterconverter

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File

class VideoProcessor(
    context: Context,
    private val onComplete: (File) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private var transformer: Transformer? = null

    fun convertToMp4(source: Uri, destination: File) {
        val editedItem = EditedMediaItem.Builder(MediaItem.fromUri(source)).build()
        transformer = Transformer.Builder(appContext)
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
                    onError(exportException.message ?: "Video tidak dapat dikonversi pada perangkat ini.")
                }
            })
            .build()
        try {
            transformer?.start(editedItem, destination.absolutePath)
        } catch (error: Exception) {
            destination.delete()
            onError(error.message ?: "Gagal memulai konversi video.")
        }
    }

    fun cancel() {
        transformer?.cancel()
    }
}
