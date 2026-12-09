package com.shofyan173.mediamasterconverter

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val pickFiles = 100
    private val pickFolder = 101
    private val pickSourceFolder = 102
    private val executor = Executors.newSingleThreadExecutor()
    private var outputFolder: Uri? = null
    private var selectedFiles: List<Uri> = emptyList()
    private var videoQueue: List<Uri> = emptyList()
    private var videoIndex = 0
    private var videoSuccess = 0
    private var videoFailed = 0
    private var compressVideoQueue = false
    private var compressionPercent = 35
    private var activeProcessor: VideoProcessor? = null
    private var activeAudioProcessor: AudioProcessor? = null
    private var audioQueue: List<Uri> = emptyList()
    private var audioIndex = 0
    private var audioSuccess = 0
    private var audioFailed = 0
    private lateinit var status: TextView
    private lateinit var fileList: TextView
    private lateinit var progressLabel: TextView
    private lateinit var progressBar: ProgressBar
    private val preferences by lazy { getSharedPreferences("media_master_settings", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF080D1B.toInt()
        window.navigationBarColor = 0xFF080D1B.toInt()
        render()
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFF080D1B.toInt())
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 20)
        }
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 22, 22, 22)
            background = roundedBackground(0xFF121D33.toInt(), 24, 0xFF21D4E8.toInt())
            elevation = 5f
        }
        hero.addView(TextView(this).apply {
            text = "✦  MEDIA MASTER"
            textSize = 12f
            letterSpacing = 0.16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF7FE7F2.toInt())
        })
        hero.addView(TextView(this).apply {
            text = "Converter"
            textSize = 30f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 6, 0, 3)
        })
        hero.addView(TextView(this).apply {
            text = "Semua kebutuhan media dalam satu aplikasi"
            textSize = 13f
            setTextColor(0xFFD5DFEC.toInt())
        })
        content.addView(hero, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8 })
        addSection(content, "1. SUMBER & TUJUAN")
        addAction(content, "Pilih file media (bisa banyak)") { chooseFiles() }
        addAction(content, "Pilih seluruh folder sumber") { chooseSourceFolder() }
        addAction(content, "Pilih folder penyimpanan hasil") { chooseOutputFolder() }
        addAction(content, "Kosongkan pilihan file") {
            selectedFiles = emptyList()
            updateFileList()
            status.text = "Pilihan file dikosongkan."
        }

        fileList = TextView(this).apply {
            text = "Belum ada file dipilih."
            textSize = 13f
            setTextColor(0xFFE6F0FF.toInt())
            setPadding(14, 14, 14, 14)
            background = roundedBackground(0xFF111B2D.toInt(), 16, 0xFF263B59.toInt())
        }
        content.addView(fileList)
        addSection(content, "2. FOTO & AI")
        addAction(content, "Konversi foto ke JPG") { processImages("image/jpeg") }
        addAction(content, "Kompres foto • atur kualitas & estimasi") { showPhotoCompressionSettings() }
        addAction(content, "Tingkatkan kualitas foto (offline)") { enhancePhotosBatch() }
        addAction(content, "Konversi foto ke PNG") { processImages("image/png") }
        addAction(content, "Konversi / kompres foto ke WEBP") { processImages("image/webp", 80) }
        addAction(content, "AI hapus background semua subjek → PNG transparan") { removeBackgroundBatch() }

        addSection(content, "3. VIDEO & AUDIO")
        addAction(content, "⇄   Konversi video ke MP4") { startVideoConversion(false) }
        addAction(content, "▣   Kompres video • atur ukuran & kualitas") { showCompressionSettings() }
        addAction(content, "Ekstrak audio video ke AAC / M4A") { extractAudioBatch() }

        addSection(content, "4. AI & PENGATURAN")
        addAction(content, "Pengaturan Gemini API") { showGeminiSettings() }
        status = TextView(this).apply {
            text = "Pilih file dan folder hasil. File asli tidak akan ditimpa."
            textSize = 13f
            setTextColor(0xFFD6E3F5.toInt())
            setPadding(4, 18, 4, 8)
        }
        content.addView(status)
        progressLabel = TextView(this).apply { text = "Siap • 0%"; textSize = 12f; setTextColor(0xFF9FB1CC.toInt()); setPadding(2, 12, 2, 6) }
        content.addView(progressLabel)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = 0 }
        content.addView(progressBar, LinearLayout.LayoutParams(-1, 12).apply { bottomMargin = 18 })
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun roundedBackground(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusDp * resources.displayMetrics.density
            if (strokeColor != null) setStroke(resources.displayMetrics.density.toInt().coerceAtLeast(1), strokeColor)
        }

    private fun addAction(parent: LinearLayout, label: String, action: () -> Unit) {
        parent.addView(Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(18, 15, 18, 15)
            setTextColor(0xFFEAFBFF.toInt())
            background = roundedBackground(0xFF14243A.toInt(), 16, 0xFF2C5470.toInt())
            elevation = 2f
            stateListAnimator = null
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = 9
        })
    }

    private fun addSection(parent: LinearLayout, label: String) {
        parent.addView(TextView(this).apply {
            text = label
            textSize = 11f
            letterSpacing = 0.10f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF47D9E8.toInt())
            setPadding(5, 22, 5, 10)
        })
    }

    private fun chooseFiles() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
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
                val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                list.distinct().forEach { uri ->
                    try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) { }
                }
                selectedFiles = list.distinct()
                updateFileList()
                status.text = "${selectedFiles.size} file dipilih. File sumber hanya dibaca."
            }
            pickFolder -> {
                val folder = data.data ?: return
                outputFolder = folder
                val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                try { contentResolver.takePersistableUriPermission(folder, flags) } catch (_: Exception) { }
                status.text = "Folder hasil dipilih. File asli tidak akan diubah."
            }
            pickSourceFolder -> {
                val folder = data.data ?: return
                val flags = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
                try { contentResolver.takePersistableUriPermission(folder, flags) } catch (_: Exception) { }
                status.text = "Memindai folder sumber..."
                executor.execute {
                    val found = mutableListOf<Uri>()
                    try {
                        scanFolder(folder, DocumentsContract.getTreeDocumentId(folder), found, 0)
                    } catch (_: Exception) { }
                    runOnUiThread {
                        selectedFiles = (selectedFiles + found).distinct()
                        updateFileList()
                        status.text = "Folder dipindai: ${found.size} media ditemukan. Total pilihan: ${selectedFiles.size}."
                    }
                }
            }
        }
    }

    private fun chooseSourceFolder() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), pickSourceFolder)
    }

    private fun scanFolder(tree: Uri, documentId: String, results: MutableList<Uri>, depth: Int) {
        if (depth > 20 || results.size >= 5000) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        contentResolver.query(children, projection, null, null, null)?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext() && results.size < 5000) {
                val childId = cursor.getString(idColumn)
                val mime = cursor.getString(mimeColumn) ?: ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    scanFolder(tree, childId, results, depth + 1)
                } else if (mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/")) {
                    results.add(DocumentsContract.buildDocumentUriUsingTree(tree, childId))
                }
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

    private fun mediaMimeType(uri: Uri): String {
        val providerType = try { contentResolver.getType(uri) } catch (_: Exception) { null }
        if (!providerType.isNullOrBlank()) return providerType
        val extension = displayName(uri).substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: ""
    }

    private fun showPhotoCompressionSettings() {
        if (selectedFiles.isEmpty()) { toast("Pilih foto terlebih dahulu."); return }
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        val photos = selectedFiles.filter { mediaMimeType(it).startsWith("image/") }
        if (photos.isEmpty()) { toast("Tidak ada foto pada pilihan."); return }
        val sizes = photos.map { uri ->
            contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) it.getLong(0).coerceAtLeast(0L) else 0L
            } ?: 0L
        }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 4) }
        val title = TextView(this).apply { textSize = 20f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(0xFF176B82.toInt()) }
        val summary = TextView(this).apply { textSize = 13f; setTextColor(0xFFD6E3F5.toInt()); setPadding(0, 8, 0, 8) }
        val seek = SeekBar(this).apply { max = 85; progress = 65 }
        panel.addView(TextView(this).apply { text = "Kualitas JPEG: kualitas tinggi menghasilkan file lebih besar. Foto asli tidak ditimpa."; textSize = 13f; setTextColor(0xFF9FB1CC.toInt()) })
        panel.addView(title); panel.addView(seek); panel.addView(summary)
        fun refresh() {
            val quality = (seek.progress + 10).coerceIn(10, 95)
            val original = sizes.sum()
            // Heuristic only: actual size depends on image content and encoder.
            val ratio = (0.12 + quality / 100.0 * 0.78)
            val estimated = (original * ratio).toLong()
            title.text = "Kualitas $quality%"
            summary.text = "Jumlah foto: ${photos.size}\nUkuran awal: ${formatBytes(original)}\nPerkiraan hasil: ${formatBytes(estimated)}\nEstimasi, bukan jaminan ukuran akhir."
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) = refresh()
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        refresh()
        AlertDialog.Builder(this).setTitle("Kompres foto").setView(panel)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Mulai kompres") { _, _ -> processImages("image/jpeg", seek.progress + 10, "_compressed") }
            .show()
    }

    private fun enhancePhotosBatch() {
        if (selectedFiles.isEmpty()) { toast("Pilih foto terlebih dahulu."); return }
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        val photos = selectedFiles.filter { mediaMimeType(it).startsWith("image/") }
        if (photos.isEmpty()) { toast("Tidak ada foto pada pilihan."); return }
        setProgress(0, "Meningkatkan kualitas ${photos.size} foto")
        executor.execute {
            var success = 0
            var failed = 0
            photos.forEachIndexed { index, uri ->
                var original: Bitmap? = null
                var enhanced: Bitmap? = null
                val temp = File(cacheDir, "mmc_enhanced_${System.nanoTime()}.jpg")
                try {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    val options = BitmapFactory.Options().apply { inSampleSize = calculateSample(bounds.outWidth, bounds.outHeight); inPreferredConfig = Bitmap.Config.ARGB_8888 }
                    original = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                        ?: throw IllegalArgumentException("Gambar tidak dapat dibaca.")
                    enhanced = ImageEnhancer.enhance(original!!, 55)
                    temp.outputStream().use { if (!enhanced!!.compress(Bitmap.CompressFormat.JPEG, 94, it)) error("Gagal menyimpan foto.") }
                    val base = displayName(uri).substringBeforeLast('.', "photo")
                    if (copyToChosenFolder(temp, "${base}_enhanced_${index + 1}.jpg", "image/jpeg")) success++ else failed++
                } catch (_: Exception) { failed++ }
                finally { original?.recycle(); enhanced?.recycle(); temp.delete() }
                setProgress((index + 1) * 100 / photos.size, "Peningkatan foto ${index + 1}/${photos.size}")
            }
            runOnUiThread { status.text = "Peningkatan foto selesai: $success berhasil, $failed gagal. Pemrosesan offline; file asli tetap utuh." }
        }
    }

    private fun processImages(mime: String, quality: Int = 92, outputSuffix: String = "_converted") {
        if (selectedFiles.isEmpty()) { toast("Pilih file terlebih dahulu."); return }
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        val images = selectedFiles.filter { mediaMimeType(it).startsWith("image/") }
        if (images.isEmpty()) { toast("Tidak ada foto pada pilihan file."); return }
        setProgress(0, "Memproses " + images.size + " foto")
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
                    val format = when (mime) {
                        "image/png" -> Bitmap.CompressFormat.PNG
                        "image/webp" -> Bitmap.CompressFormat.WEBP
                        else -> Bitmap.CompressFormat.JPEG
                    }
                    val extension = when (mime) {
                        "image/png" -> ".png"
                        "image/webp" -> ".webp"
                        else -> ".jpg"
                    }
                    val temp = File(cacheDir, "photo_${System.nanoTime()}$extension")
                    val encoded = temp.outputStream().use { image.compress(format, quality, it) }
                    if (!encoded) throw IllegalStateException("Gagal mengodekan foto.")
                    val base = displayName(uri).substringBeforeLast('.', "photo")
                    if (copyToChosenFolder(temp, "${base}${outputSuffix}_${index + 1}$extension", mime)) success++ else skipped++
                    temp.delete()
                } catch (_: Exception) { skipped++ }
                finally { bitmap?.recycle() }
                setProgress((index + 1) * 100 / images.size, "Foto " + (index + 1) + "/" + images.size)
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
        while (maxOf(w / sample, h / sample) > 3072 ||
            (w.toLong() * h.toLong()) / (sample.toLong() * sample.toLong()) > 12_000_000L
        ) {
            sample *= 2
        }
        return sample
    }

    private fun startVideoConversion(compress: Boolean) {
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        videoQueue = selectedFiles.filter { mediaMimeType(it).startsWith("video/") }
        if (videoQueue.isEmpty()) { toast("Pilih satu atau beberapa video terlebih dahulu."); return }
        compressVideoQueue = compress
        videoIndex = 0
        videoSuccess = 0
        videoFailed = 0
        convertNextVideo()
    }

    private data class VideoInfo(val durationMs: Long, val bitrate: Int, val sizeBytes: Long)

    private fun readVideoInfo(uri: Uri): VideoInfo {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(this, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            val size = contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) it.getLong(0).coerceAtLeast(0L) else 0L
            } ?: 0L
            return VideoInfo(duration, bitrate, size)
        } finally { retriever.release() }
    }

    private fun estimatedTargetVideoBitrate(info: VideoInfo, reductionPercent: Int): Int {
        val sourceTotal = if (info.bitrate > 0) info.bitrate.toLong()
            else if (info.durationMs > 0 && info.sizeBytes > 0) info.sizeBytes * 8_000L / info.durationMs
            else 1_500_000L
        val desiredTotal = sourceTotal * (100 - reductionPercent).coerceIn(10, 85) / 100L
        val sourceVideo = (sourceTotal - 96_000L).coerceAtLeast(120_000L)
        return (desiredTotal - 96_000L).coerceAtLeast(120_000L).coerceAtMost(sourceVideo).toInt()
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Tidak diketahui"
        return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    private fun estimateCompressedSize(info: VideoInfo, reductionPercent: Int): Long {
        if (info.durationMs <= 0L) return 0L
        val outputBitrate = estimatedTargetVideoBitrate(info, reductionPercent).toLong() + 96_000L
        return outputBitrate * info.durationMs / 8_000L
    }

    private fun showCompressionSettings() {
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        val videos = selectedFiles.filter { mediaMimeType(it).startsWith("video/") }
        if (videos.isEmpty()) { toast("Pilih satu atau beberapa video terlebih dahulu."); return }
        val infos = videos.map { uri -> runCatching { readVideoInfo(uri) }.getOrDefault(VideoInfo(0L, 0, 0L)) }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 4) }
        val percentLabel = TextView(this).apply {
            textSize = 21f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF176B82.toInt())
            setPadding(0, 12, 0, 8)
        }
        val summary = TextView(this).apply { textSize = 13f; setTextColor(0xFFD6E3F5.toInt()) }
        val estimate = TextView(this).apply { textSize = 13f; setTextColor(0xFF9FB1CC.toInt()); setPadding(0, 8, 0, 8) }
        val seek = SeekBar(this).apply { max = 75; progress = compressionPercent - 10 }
        panel.addView(TextView(this).apply {
            text = "Geser untuk menentukan target pengurangan ukuran. Video asli tetap aman dan tidak ditimpa."
            textSize = 13f
            setTextColor(0xFF9FB1CC.toInt())
        })
        panel.addView(percentLabel)
        panel.addView(seek)
        panel.addView(TextView(this).apply {
            text = "10% • Kualitas lebih tinggi                         85% • Ukuran lebih kecil"
            textSize = 10f
            setTextColor(0xFF8FA4C2.toInt())
        })
        panel.addView(summary)
        panel.addView(estimate)
        fun refreshEstimate() {
            val reduction = seek.progress + 10
            compressionPercent = reduction
            val originalBytes = infos.sumOf { it.sizeBytes }
            val outputBytes = infos.indices.sumOf { estimateCompressedSize(infos[it], reduction) }
            percentLabel.text = "Target pengurangan $reduction%"
            summary.text = "File: ${videos.size} video\nUkuran awal: ${formatBytes(originalBytes)}"
            estimate.text = "Perkiraan hasil: ${formatBytes(outputBytes)}\nPerkiraan, hasil akhir tergantung encoder perangkat."
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) = refreshEstimate()
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        refreshEstimate()
        val dialog = AlertDialog.Builder(this).setTitle("Kompres video").setView(panel)
            .setNegativeButton("Batal", null).setPositiveButton("Mulai kompres", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                dialog.dismiss()
                startVideoCompression(compressionPercent)
            }
        }
        dialog.show()
    }

    private fun startVideoCompression(reductionPercent: Int) {
        compressionPercent = reductionPercent
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        videoQueue = selectedFiles.filter { mediaMimeType(it).startsWith("video/") }
        if (videoQueue.isEmpty()) { toast("Pilih video terlebih dahulu."); return }
        compressVideoQueue = true
        videoIndex = 0
        videoSuccess = 0
        videoFailed = 0
        convertNextVideo()
    }

    private fun convertNextVideo() {
        if (videoIndex >= videoQueue.size) {
            status.text = if (compressVideoQueue) "Kompresi selesai: $videoSuccess berhasil, $videoFailed gagal. Hasil yang lebih besar dari file asli otomatis ditolak." else "Konversi video selesai: $videoSuccess berhasil, $videoFailed gagal."
            activeProcessor = null
            return
        }
        val uri = videoQueue[videoIndex]
        val index = videoIndex + 1
        setProgress((videoIndex * 100) / videoQueue.size, (if (compressVideoQueue) "Kompres video " else "Konversi video ") + index + "/" + videoQueue.size)
        val temp = File(cacheDir, "mmc_video_${System.nanoTime()}.mp4")
        activeProcessor = VideoProcessor(
            this,
            onComplete = { file ->
                executor.execute {
                    val base = displayName(uri).substringBeforeLast('.', "video")
                    val suffix = if (compressVideoQueue) "_compressed_$index.mp4" else "_converted_$index.mp4"
                    val originalSize = if (compressVideoQueue) runCatching { readVideoInfo(uri).sizeBytes }.getOrDefault(0L) else 0L
                    val outputIsLarger = compressVideoQueue && originalSize > 0L && file.length() >= originalSize
                    val copied = if (outputIsLarger) false else copyToChosenFolder(file, "$base$suffix", "video/mp4")
                    file.delete()
                    runOnUiThread {
                        if (copied) videoSuccess++ else videoFailed++
                        videoIndex++
                        setProgress(videoIndex * 100 / videoQueue.size, "Video " + videoIndex + "/" + videoQueue.size)
                        convertNextVideo()
                    }
                }
            },
            onProgress = { filePercent ->
                val overall = ((videoIndex * 100) + filePercent) / videoQueue.size.coerceAtLeast(1)
                setProgress(overall, (if (compressVideoQueue) "Kompres video " else "Konversi video ") + index + "/" + videoQueue.size)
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
        val targetBitrate = if (compressVideoQueue) {
            runCatching { estimatedTargetVideoBitrate(readVideoInfo(uri), compressionPercent) }.getOrDefault(800_000)
        } else null
        activeProcessor?.convertToMp4(uri, temp, targetBitrate)
    }

    private fun extractAudioBatch() {
        if (selectedFiles.isEmpty()) { toast("Pilih video terlebih dahulu."); return }
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        audioQueue = selectedFiles.filter { mediaMimeType(it).startsWith("video/") }
        if (audioQueue.isEmpty()) { toast("Tidak ada video pada pilihan."); return }
        audioIndex = 0
        audioSuccess = 0
        audioFailed = 0
        extractNextAudio()
    }

    private fun extractNextAudio() {
        if (audioIndex >= audioQueue.size) {
            status.text = "Ekstraksi audio selesai: $audioSuccess berhasil, $audioFailed gagal."
            activeAudioProcessor = null
            return
        }
        val uri = audioQueue[audioIndex]
        val index = audioIndex + 1
        val temp = File(cacheDir, "mmc_audio_${System.nanoTime()}.mp4")
        setProgress((audioIndex * 100) / audioQueue.size, "Ekstrak audio " + index + "/" + audioQueue.size)
        activeAudioProcessor = AudioProcessor(
            this,
            onComplete = { file ->
                executor.execute {
                    val base = displayName(uri).substringBeforeLast('.', "video")
                    val copied = copyToChosenFolder(file, "${base}_audio_$index.m4a", "audio/mp4")
                    file.delete()
                    runOnUiThread {
                        if (copied) audioSuccess++ else audioFailed++
                        audioIndex++
                        setProgress(audioIndex * 100 / audioQueue.size, "Audio " + audioIndex + "/" + audioQueue.size)
                        extractNextAudio()
                    }
                }
            },
            onError = { message ->
                temp.delete()
                audioFailed++
                audioIndex++
                runOnUiThread {
                    status.text = "Ekstraksi audio $index gagal: $message"
                    extractNextAudio()
                }
            }
        )
        activeAudioProcessor?.extractAsAac(uri, temp)
    }

    private fun removeBackgroundBatch() {
        if (selectedFiles.isEmpty()) { toast("Pilih foto terlebih dahulu."); return }
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        val images = selectedFiles.filter { mediaMimeType(it).startsWith("image/") }
        if (images.isEmpty()) { toast("Tidak ada foto pada pilihan."); return }
        setProgress(0, "AI menghapus background dari " + images.size + " foto")
        executor.execute {
            var success = 0
            var failed = 0
            images.forEachIndexed { index, uri ->
                var original: Bitmap? = null
                var cutout: Bitmap? = null
                val temp = File(cacheDir, "mmc_cutout_${System.nanoTime()}.png")
                try {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = calculateSample(bounds.outWidth, bounds.outHeight)
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    original = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                        ?: throw IllegalArgumentException("Gambar tidak dapat dibaca.")
                    cutout = BackgroundRemover.removeSubjectBackground(original!!)
                    temp.outputStream().use { out ->
                        if (!cutout!!.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                            throw IllegalStateException("Gagal menyimpan PNG transparan.")
                        }
                    }
                    val base = displayName(uri).substringBeforeLast('.', "photo")
                    if (copyToChosenFolder(temp, "${base}_transparent_${index + 1}.png", "image/png")) success++ else failed++
                } catch (_: Exception) { failed++ }
                finally {
                    original?.recycle()
                    cutout?.recycle()
                    temp.delete()
                }
                setProgress((index + 1) * 100 / images.size, "AI background remover " + (index + 1) + "/" + images.size)
            }
            runOnUiThread {
                status.text = "AI penghapus background selesai: $success berhasil, $failed gagal. Mendukung manusia, hewan, dan objek; model diunduh saat pertama kali digunakan."
            }
        }
    }

    private fun showGeminiSettings() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 12, 24, 4) }
        val keyInput = EditText(this).apply { hint = "Masukkan Gemini API key"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setText(preferences.getString("gemini_key", "")) }
        val modelOptions = listOf(
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemini-3.5-flash-lite",
            "gemini-3.5-flash"
        )
        val savedModel = preferences.getString("gemini_model", "gemini-3.8-flash") ?: "gemini-3.8-flash"
        val modelSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, modelOptions)
            setSelection(modelOptions.indexOf(savedModel).coerceAtLeast(0))
        }
        panel.addView(TextView(this).apply { text = "API key disimpan di perangkat ini. Gunakan API key milik Anda sendiri."; textSize = 13f })
        panel.addView(keyInput)
        panel.addView(TextView(this).apply { text = "Pilih mesin Gemini (minimal generasi 3.5):"; textSize = 13f; setPadding(0, 12, 0, 4) })
        panel.addView(modelSpinner)
        val dialog = AlertDialog.Builder(this).setTitle("Pengaturan Gemini AI").setView(panel).setPositiveButton("Simpan", null).setNeutralButton("Uji koneksi", null).setNegativeButton("Tutup", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                preferences.edit().putString("gemini_key", keyInput.text.toString().trim()).putString("gemini_model", modelSpinner.selectedItem.toString()).apply()
                toast("Pengaturan Gemini disimpan di perangkat.")
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val key = keyInput.text.toString().trim()
                val model = modelSpinner.selectedItem.toString()
                if (key.isBlank()) { keyInput.error = "API key wajib diisi"; return@setOnClickListener }
                preferences.edit().putString("gemini_key", key).putString("gemini_model", model).apply()
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = false
                executor.execute {
                    try {
                        val answer = GeminiClient.generate(key, model, "Balas singkat: koneksi Gemini AI berhasil.")
                        runOnUiThread { if (!isFinishing) { toast("Gemini aktif: " + answer.take(100)); dialog.dismiss() } }
                    } catch (error: Exception) {
                        runOnUiThread { if (!isFinishing) { toast("Uji Gemini gagal: " + (error.message ?: "Periksa API key dan model.")); dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = true } }
                    }
                }
            }
        }
        dialog.show()
    }
    private fun updateFileList() {
        val names = selectedFiles.take(25).mapIndexed { i, uri -> (i + 1).toString() + ". " + displayName(uri) }
        val suffix = if (selectedFiles.size > 25) "\n... dan " + (selectedFiles.size - 25) + " file lainnya" else ""
        fileList.text = if (names.isEmpty()) "Belum ada file dipilih." else "FILE TERPILIH (" + selectedFiles.size + ")\n" + names.joinToString("\n") + suffix
    }

    private fun setProgress(value: Int, label: String) {
        runOnUiThread {
            val percent = value.coerceIn(0, 100)
            progressBar.setProgress(percent, true)
            progressLabel.text = label + " • " + percent + "%"
        }
    }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        activeProcessor?.cancel()
        activeAudioProcessor?.cancel()
        executor.shutdown()
        super.onDestroy()
    }
}
