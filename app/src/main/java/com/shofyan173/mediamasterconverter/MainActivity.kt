package com.shofyan173.mediamasterconverter

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.InputStream
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val pickFiles = 100
    private val pickFolder = 101
    private val executor = Executors.newSingleThreadExecutor()
    private var outputFolder: Uri? = null
    private var selectedFiles: List<Uri> = emptyList()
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
        addAction(content, "Video converter & compressor") {
            toast("Mesin video sedang disiapkan pada tahap berikutnya.")
        }
        addAction(content, "Ekstrak audio dari video") {
            toast("Ekstraksi audio akan ditambahkan pada tahap berikutnya.")
        }
        addAction(content, "Hapus background menjadi PNG") {
            toast("Fitur ini memerlukan model segmentasi lokal; belum diaktifkan.")
        }
        addAction(content, "Pengaturan Gemini API") {
            toast("Integrasi Gemini akan ditambahkan sebagai fitur opsional.")
        }
        status = TextView(this).apply {
            text = "Pilih file untuk memulai. File asli tidak akan ditimpa."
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
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        startActivityForResult(intent, pickFolder)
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
                selectedFiles = list
                status.text = "${list.size} file dipilih. Pilih salah satu tindakan."
            }
            pickFolder -> {
                outputFolder = data.data
                val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                contentResolver.takePersistableUriPermission(data.data!!, flags)
                status.text = "Folder hasil sudah dipilih. File asli tetap aman."
            }
        }
    }

    private fun processImages(mime: String, quality: Int = 92) {
        val folder = outputFolder
        if (selectedFiles.isEmpty()) { toast("Pilih file terlebih dahulu."); return }
        if (folder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        val images = selectedFiles
        status.text = "Memproses foto..."
        executor.execute {
            var success = 0
            var skipped = 0
            images.forEachIndexed { index, uri ->
                try {
                    val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    if (bitmap == null) { skipped++; return@forEachIndexed }
                    val treeId = DocumentsContract.getTreeDocumentId(folder)
                    val parent = DocumentsContract.buildDocumentUriUsingTree(folder, treeId)
                    val ext = if (mime == "image/png") ".png" else ".jpg"
                    val name = "MMC_${System.currentTimeMillis()}_${index + 1}$ext"
                    val target = DocumentsContract.createDocument(contentResolver, parent, mime, name)
                    if (target == null) { skipped++; bitmap.recycle(); return@forEachIndexed }
                    val ok = contentResolver.openOutputStream(target)?.use { out ->
                        val format = if (mime == "image/png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                        bitmap.compress(format, quality, out)
                    } ?: false
                    bitmap.recycle()
                    if (ok) success++ else skipped++
                } catch (_: Exception) { skipped++ }
            }
            runOnUiThread {
                status.text = "Selesai: $success berhasil, $skipped dilewati. File asli tidak diubah."
                toast("Pemrosesan foto selesai.")
            }
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
