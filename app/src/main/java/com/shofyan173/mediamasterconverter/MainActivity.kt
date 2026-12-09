package com.shofyan173.mediamasterconverter

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val pickFiles = 100
    private val pickFolder = 101
    private val executor = Executors.newSingleThreadExecutor()
    private var outputFolder: Uri? = null
    private var selectedFiles: List<Uri> = emptyList()
    private var videoQueue: List<Uri> = emptyList()
    private var videoIndex = 0
    private var videoSuccess = 0
    private var videoFailed = 0
    private var activeProcessor: VideoProcessor? = null
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFFF4F6FA.toInt())
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 20)
        }
        content.addView(TextView(this).apply {
            text = "Media Master Converter"
            textSize = 26f
            setTextColor(0xFF17243A.toInt())
            setPadding(0, 8, 0, 4)
        })
        content.addView(TextView(this).apply {
            text = "Offline-first video & photo toolkit"
            textSize = 14f
            setTextColor(0xFF617086.toInt())
            setPadding(0, 0, 0, 20)
        })
        addAction(content, "Pilih file (bisa banyak)") { chooseFiles() }
        addAction(content, "Pilih folder hasil") { chooseOutputFolder() }
        addAction(content, "Kompres / konversi foto ke JPG") { processImages("image/jpeg") }
        addAction(content, "Konversi foto ke PNG") { processImages("image/png") }
        addAction(content, "Kompres foto (JPG kualitas 75%)") { processImages("image/jpeg", 75) }
        addAction(content, "Konversi video ke MP4 (H.264/AAC)") { startVideoConversion(false) }
        addAction(content, "Ekstrak audio AAC dari video") { extractAudioBatch() }
        addAction(content, "Kompres video (target bitrate 1,5 Mbps)") { startVideoConversion(true) }
        addAction(content, "Hapus background menjadi PNG") {
            toast("Penghapus background offline memerlukan model segmentasi; sedang disiapkan.")
        }
        addAction(content, "Pengaturan Gemini API") {
            toast("Pengaturan Gemini akan ditambahkan setelah fitur pemrosesan lokal stabil.")
        }
        status = TextView(this).apply {
            text = "Pilih file dan folder hasil. File asli tidak akan ditimpa."
            textSize = 13f
            setTextColor(0xFF34445A.toInt())
            setPadding(4, 18, 4, 8)
        }
        content.addView(status)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun addAction(parent: LinearLayout, label: String, action: () -> Unit) {
        parent.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = 8
        })
    }

    private fun chooseFiles() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, pickFiles)
    }

    private fun chooseOutputFolder() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), pickFolder)
    }

    @Deprecated("Legacy activity result API retained for API 26 compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            pickFiles -> {
                val list = mutableListOf<Uri>()
                data.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) list.add(clip.getItemAt(i).uri)
                } ?: data.data?.let { list.add(it) }
                selectedFiles = list.distinct()
                status.text = "${selectedFiles.size} file dipilih."
            }
            pickFolder -> {
                val folder = data.data ?: return
                outputFolder = folder
                val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                try { contentResolver.takePersistableUriPermission(folder, flags) } catch (_: Exception) { }
                status.text = "Folder hasil dipilih. File asli tidak akan diubah."
            }
        }
    }

    private fun outputParent(): Uri? {
        val tree = outputFolder ?: return null
        val id = DocumentsContract.getTreeDocumentId(tree)
        return DocumentsContract.buildDocumentUriUsingTree(tree, id)
    }

    private fun createOutput(name: String, mime: String): Uri? {
        val parent = outputParent() ?: return null
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return DocumentsContract.createDocument(contentResolver, parent, mime, safeName)
    }

    private fun copyToChosenFolder(source: File, outputName: String, mime: String): Boolean {
        val target = createOutput(outputName, mime) ?: return false
        return try {
            FileInputStream(source).use { input ->
                contentResolver.openOutputStream(target, "w")?.use { output -> input.copyTo(output) }
                    ?: throw IllegalStateException("Folder tujuan tidak dapat ditulis.")
            }
            true
        } catch (_: Exception) {
            try { DocumentsContract.deleteDocument(contentResolver, target) } catch (_: Exception) { }
            false
        }
    }

    private fun displayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0) ?: "media"
        }
        return "media"
    }

    private fun processImages(mime: String, quality: Int = 92) {
        if (selectedFiles.isEmpty()) { toast("Pilih file terlebih dahulu."); return }
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        val images = selectedFiles.filter { contentResolver.getType(it)?.startsWith("image/") == true }
        if (images.isEmpty()) { toast("Tidak ada foto pada pilihan file."); return }
        status.text = "Memproses ${images.size} foto..."
        executor.execute {
            var success = 0
            var skipped = 0
            images.forEachIndexed { index, uri ->
                var bitmap: Bitmap? = null
                try {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    val sample = calculateSample(bounds.outWidth, bounds.outHeight)
                    val options = BitmapFactory.Options().apply { inSampleSize = sample }
                    bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                    val image = bitmap ?: throw IllegalArgumentException("File bukan gambar yang didukung.")
                    val format = if (mime == "image/png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    val extension = if (mime == "image/png") ".png" else ".jpg"
                    val temp = File(cacheDir, "photo_${System.nanoTime()}$extension")
                    val encoded = temp.outputStream().use { image.compress(format, quality, it) }
                    if (!encoded) throw IllegalStateException("Gagal mengodekan foto.")
                    val base = displayName(uri).substringBeforeLast('.', "photo")
                    if (copyToChosenFolder(temp, "${base}_converted_${index + 1}$extension", mime)) success++ else skipped++
                    temp.delete()
                } catch (_: Exception) { skipped++ }
                finally { bitmap?.recycle() }
            }
            runOnUiThread {
                status.text = "Foto selesai: $success berhasil, $skipped gagal/dilewati. File asli tetap utuh."
            }
        }
    }

    private fun calculateSample(width: Int, height: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (w / 2 >= 2048 && h / 2 >= 2048) {
            w /= 2
            h /= 2
            sample *= 2
        }
        return sample
    }

    private fun startVideoConversion(compress: Boolean) {
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        videoQueue = selectedFiles.filter { contentResolver.getType(it)?.startsWith("video/") == true }
        if (videoQueue.isEmpty()) { toast("Pilih satu atau beberapa video terlebih dahulu."); return }
        videoIndex = 0
        videoSuccess = 0
        videoFailed = 0
        convertNextVideo()
    }

    private fun convertNextVideo() {
        if (videoIndex >= videoQueue.size) {
            status.text = "Konversi video selesai: $videoSuccess berhasil, $videoFailed gagal."
            activeProcessor = null
            return
        }
        val uri = videoQueue[videoIndex]
        val index = videoIndex + 1
        status.text = "Konversi video $index dari ${videoQueue.size}..."
        val temp = File(cacheDir, "mmc_video_${System.nanoTime()}.mp4")
        activeProcessor = VideoProcessor(
            this,
            onComplete = { file ->
                executor.execute {
                    val base = displayName(uri).substringBeforeLast('.', "video")
                    val copied = copyToChosenFolder(file, "${base}_converted_$index.mp4", "video/mp4")
                    file.delete()
                    runOnUiThread {
                        if (copied) videoSuccess++ else videoFailed++
                        videoIndex++
                        convertNextVideo()
                    }
                }
            },
            onError = {
                temp.delete()
                videoFailed++
                videoIndex++
                runOnUiThread {
                    status.text = "Video $index gagal: $it"
                    convertNextVideo()
                }
            }
        )
        activeProcessor?.convertToMp4(uri, temp, if (compress) 1_500_000 else null)
    }

    private fun extractAudioBatch() {
        if (selectedFiles.isEmpty()) { toast("Pilih video terlebih dahulu."); return }
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        val videos = selectedFiles.filter { contentResolver.getType(it)?.startsWith("video/") == true }
        if (videos.isEmpty()) { toast("Tidak ada video pada pilihan."); return }
        status.text = "Mengekstrak audio dari ${videos.size} video..."
        executor.execute {
            var success = 0
            var failed = 0
            videos.forEachIndexed { index, uri ->
                val temp = File(cacheDir, "mmc_audio_${System.nanoTime()}.m4a")
                try {
                    extractAacTrack(uri, temp)
                    val base = displayName(uri).substringBeforeLast('.', "video")
                    if (copyToChosenFolder(temp, "${base}_audio_${index + 1}.m4a", "audio/mp4")) success++ else failed++
                } catch (_: Exception) { failed++ }
                finally { temp.delete() }
            }
            runOnUiThread { status.text = "Ekstrak audio selesai: $success berhasil, $failed gagal. Format sumber harus AAC." }
        }
    }

    private fun extractAacTrack(source: Uri, destination: File) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(this, source, null)
            var audioTrack = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime == "audio/mp4a-latm") {
                    audioTrack = i
                    audioFormat = format
                    break
                }
            }
            if (audioTrack < 0 || audioFormat == null) throw IllegalArgumentException("Tidak ditemukan track AAC. Saat ini hanya AAC yang dapat diekstrak tanpa re-encode.")
            extractor.selectTrack(audioTrack)
            muxer = MediaMuxer(destination.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outputTrack = muxer.addTrack(audioFormat)
            muxer.start()
            val maxSize = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(256 * 1024) else 1024 * 1024
            val buffer = ByteBuffer.allocateDirect(maxSize)
            val info = MediaMuxer.BufferInfo()
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = extractor.sampleTime
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(outputTrack, buffer, info)
                extractor.advance()
            }
            muxer.stop()
        } finally {
            try { muxer?.release() } catch (_: Exception) { }
            extractor.release()
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        activeProcessor?.cancel()
        executor.shutdown()
        super.onDestroy()
    }
}
