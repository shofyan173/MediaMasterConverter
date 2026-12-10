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
import android.widget.ImageView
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
import org.json.JSONArray
import org.json.JSONObject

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
    private var videoNotReduced = 0
    private var compressionPercent = 35
    private var activeProcessor: VideoProcessor? = null
    private var activeAudioProcessor: AudioProcessor? = null
    private var audioQueue: List<Uri> = emptyList()
    private var audioIndex = 0
    private var audioSuccess = 0
    private var audioFailed = 0
    private lateinit var status: TextView
    private lateinit var selectedFilesView: TextView
    private lateinit var progressLabel: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var loadingSpinner: ProgressBar
    private val preferences by lazy { getSharedPreferences("media_master_settings", MODE_PRIVATE) }
    private var currentPage = "home"
    private var photoTask = "compress"
    private var videoTask = "compress"
    private var photoQuality = 75
    private var videoReduction = 35
    private var photoOutputMime = "image/jpeg"
    private var videoEnhancementMode: String? = null
    private var isProcessing = false
    private val geminiMessages = mutableListOf<Pair<String, String>>()
    private var pendingGeminiAction: JSONObject? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF080D1B.toInt()
        window.navigationBarColor = 0xFF080D1B.toInt()
        render()
    }

    private fun render() {
        window.statusBarColor = 0xFF070B18.toInt()
        window.navigationBarColor = 0xFF070B18.toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 12, 16, 8)
            setBackgroundColor(0xFF070B18.toInt())
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(4, 8, 4, 14)
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(TextView(this).apply {
            text = "✦ MEDIA MASTER"
            textSize = 11f
            letterSpacing = .18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF55E9FF.toInt())
        })
        brand.addView(TextView(this).apply {
            text = when(currentPage) {
                "home" -> "Converter"
                "history" -> "Riwayat Proses"
                "settings" -> "Pengaturan"
                "about" -> "Tentang Aplikasi"
                "photo" -> "Kompres Foto"
                "video" -> "Kompres Video"
                "background" -> "Hapus Background"
                "tools" -> "Semua Fitur"
                else -> "Media Master Converter"
            }
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
        })
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)

        if (!::selectedFilesView.isInitialized) selectedFilesView = TextView(this)
        if (!::status.isInitialized) status = TextView(this)
        if (!::progressLabel.isInitialized) progressLabel = TextView(this)
        if (!::progressBar.isInitialized) progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 18)
        }
        when(currentPage) {
            "home" -> buildHomePage(content)
            "history" -> buildHistoryPage(content)
            "settings" -> buildSettingsPage(content)
            "about" -> buildAboutPage(content)
            "photo" -> buildPhotoPage(content)
            "video" -> buildVideoPage(content)
            "background" -> buildBackgroundPage(content)
            "tools" -> buildToolsPage(content)
            "gemini" -> buildGeminiChatPage(content)
            else -> buildHomePage(content)
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER
            setPadding(4, 5, 4, 5)
            background = roundedBackground(0xFF10182C.toInt(), 22, 0xFF273A66.toInt())
        }
        listOf(Triple("home","⌂","Beranda"), Triple("history","◷","Riwayat"),
            Triple("settings","⚙","Pengaturan"), Triple("about","ⓘ","Tentang")).forEach { item ->
            val selected = currentPage == item.first
            val tab = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                setPadding(2, 3, 2, 3)
                minimumHeight = 54
                setOnClickListener { currentPage = item.first; render() }
            }
            tab.addView(TextView(this).apply {
                text = item.second; textSize = 19f
                gravity = android.view.Gravity.CENTER
                setTextColor(if(selected) 0xFF43E9FF.toInt() else 0xFF8794B4.toInt())
            })
            tab.addView(TextView(this).apply {
                text = item.third; textSize = 10f
                gravity = android.view.Gravity.CENTER
                setTypeface(null, if(selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                setTextColor(if(selected) 0xFF43E9FF.toInt() else 0xFFB4BED3.toInt())
            })
            nav.addView(tab, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(nav, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8 })
        setContentView(root)
    }

    private fun neonButton(label: String, action: () -> Unit): TextView = TextView(this).apply {
        text = label; textSize = if (label.length <= 8) 14f else 15f; gravity = android.view.Gravity.CENTER
        setTextColor(0xFFFFFFFF.toInt())
        background = roundedBackground(0xFF172440.toInt(), 16, 0xFF3B8BCE.toInt())
        setOnClickListener { action() }
    }

    private fun addHero(parent: LinearLayout) {
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 24, 22, 22)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF073A78.toInt(), 0xFF32106C.toInt(), 0xFF15162F.toInt())).apply {
                cornerRadius = 28f
                setStroke(2, 0xFF4C7BFF.toInt())
            }
            elevation = 8f
        }
        hero.addView(TextView(this).apply {
            text = "◉  M C"; textSize = 32f; gravity = android.view.Gravity.CENTER; includeFontPadding = false
            setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(0xFF63E9FF.toInt())
        })
        hero.addView(TextView(this).apply {
            text = "Media Master"; textSize = 24f; gravity = android.view.Gravity.CENTER; includeFontPadding = false
            setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt())
        })
        hero.addView(TextView(this).apply {
            text = "Converter"; textSize = 23f; gravity = android.view.Gravity.CENTER; includeFontPadding = false
            setTypeface(null, android.graphics.Typeface.BOLD_ITALIC); setTextColor(0xFFE24BFF.toInt())
        })
        hero.addView(TextView(this).apply {
            text = "Satu Aplikasi, Semua Solusi Media"; textSize = 13f
            gravity = android.view.Gravity.CENTER; setTextColor(0xFFD8E8FF.toInt())
            setPadding(0, 8, 0, 0)
        })
        parent.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 16 })
    }

    private fun featureCard(parent: LinearLayout, icon: String, title: String, subtitle: String,
                           colors: IntArray, action: () -> Unit) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(12, 10, 10, 10)
            background = GradientDrawable().apply {
                setColor(colors.first())
                cornerRadius = 14f
                setStroke(1, 0x665EDCFF)
            }
            setOnClickListener { action() }
            elevation = 3f
            isClickable = true
            isFocusable = true
        }
        val iconView = TextView(this).apply {
            text = icon
            textSize = 27f
            gravity = android.view.Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
        }
        card.addView(iconView, LinearLayout.LayoutParams(38, 42))
        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(9, 0, 0, 0)
        }
        textColumn.addView(TextView(this).apply {
            text = title
            textSize = 13f
            maxLines = 2
            includeFontPadding = false
            gravity = android.view.Gravity.CENTER_VERTICAL
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
        })
        textColumn.addView(TextView(this).apply {
            text = subtitle
            textSize = 10f
            maxLines = 3
            includeFontPadding = false
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.0f)
            setTextColor(0xFFE4EDFF.toInt())
            setPadding(0, 3, 0, 0)
        })
        card.addView(textColumn, LinearLayout.LayoutParams(0, -2, 1f))
        parent.addView(card, LinearLayout.LayoutParams(0, 112, 1f).apply {
            setMargins(4, 5, 4, 7)
        })
    }

    private fun addFeatureRow(parent: LinearLayout, a: Triple<String,String,String>, b: Triple<String,String,String>,
                              ca: IntArray, cb: IntArray, actionA: () -> Unit, actionB: () -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        featureCard(row, a.first, a.second, a.third, ca, actionA)
        featureCard(row, b.first, b.second, b.third, cb, actionB)
        parent.addView(row)
    }

    private fun sectionTitle(parent: LinearLayout, title: String, subtitle: String? = null) {
        parent.addView(TextView(this).apply {
            text = title.uppercase(); textSize = 11f; letterSpacing = .12f
            setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(0xFF55DFF8.toInt())
            setPadding(4, 18, 4, 8)
        })
        if (subtitle != null) parent.addView(TextView(this).apply {
            text = subtitle; textSize = 12f; setTextColor(0xFF9EABC8.toInt())
            setPadding(4, 0, 4, 8)
        })
    }

    private fun actionPanel(parent: LinearLayout, title: String, description: String, actionLabel: String, action: () -> Unit) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(16, 16, 16, 16)
            background = roundedBackground(0xFF131F39.toInt(), 20, 0xFF3C4F82.toInt())
        }
        panel.addView(TextView(this).apply { text = title; textSize = 16f; maxLines = 2; includeFontPadding = false; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt()) })
        panel.addView(TextView(this).apply { text = description; textSize = 11f; maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END; includeFontPadding = false; setTextColor(0xFFB9C8E3.toInt()); setPadding(0, 6, 0, 12) })
        panel.addView(neonButton(if (actionLabel == "PENGATURAN GEMINI") "SETUP" else if (actionLabel == "PILIH FOLDER HASIL") "PILIH" else actionLabel) { action() }, LinearLayout.LayoutParams(-1, 40))
        parent.addView(panel, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })
    }

    private fun comparisonPanel(parent: LinearLayout, beforeTitle: String, afterTitle: String, beforeIcon: String, afterIcon: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun sample(label: String, icon: String, gradient: IntArray): LinearLayout {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER
                setPadding(8, 18, 8, 18)
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, gradient).apply { cornerRadius = 16f }
            }
            box.addView(TextView(this).apply { text = icon; textSize = 42f; gravity = android.view.Gravity.CENTER; setTextColor(0xFFFFFFFF.toInt()) })
            box.addView(TextView(this).apply { text = label; textSize = 10f; maxLines = 2; gravity = android.view.Gravity.CENTER; includeFontPadding = false; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt()) })
            return box
        }
        row.addView(sample(beforeTitle, beforeIcon, intArrayOf(0xFF24517C.toInt(),0xFF17233E.toInt())), LinearLayout.LayoutParams(0, 132, 1f).apply { setMargins(2,2,5,2) })
        row.addView(sample(afterTitle, afterIcon, intArrayOf(0xFF402080.toInt(),0xFF142A55.toInt())), LinearLayout.LayoutParams(0, 132, 1f).apply { setMargins(5,2,2,2) })
        parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 10 })
        parent.addView(TextView(this).apply {
            text = "← SEBELUM                 SESUDAH →"; textSize = 9f; includeFontPadding = false
            gravity = android.view.Gravity.CENTER; setTextColor(0xFF9EB7E7.toInt())
            setPadding(0, 0, 0, 12)
        })
    }

    private fun buildHomePage(parent: LinearLayout) {
        // Restore the app branding that was unintentionally omitted during the dashboard rebuild.
        val brandBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(14, 12, 14, 12)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF073A78.toInt(), 0xFF32106C.toInt(), 0xFF15162F.toInt())).apply {
                cornerRadius = 20f
                setStroke(1, 0x665EDCFF)
            }
            elevation = 3f
        }
        val logo = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            contentDescription = "Logo Media Master Converter"
        }
        brandBanner.addView(logo, LinearLayout.LayoutParams(54, 54).apply { marginEnd = 13 })
        val brandText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brandText.addView(TextView(this).apply {
            text = "MEDIA MASTER"
            textSize = 18f; includeFontPadding = false
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
        })
        brandText.addView(TextView(this).apply {
            text = "CONVERTER"
            textSize = 16f; includeFontPadding = false; letterSpacing = .12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF63E9FF.toInt())
        })
        brandText.addView(TextView(this).apply {
            text = "Satu Aplikasi, Semua Solusi Media"
            textSize = 11f; setTextColor(0xFFD8E8FF.toInt())
            setPadding(0, 4, 0, 0)
        })
        brandBanner.addView(brandText, LinearLayout.LayoutParams(0, -2, 1f))
        parent.addView(brandBanner, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })

        val geminiCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(16, 14, 16, 14)
            background = roundedBackground(0xFF17264A.toInt(), 16, 0xFF5B70E8.toInt())
            setOnClickListener { currentPage = "gemini"; render() }
        }
        val geminiInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        geminiInfo.addView(TextView(this).apply {
            text = "✦ GEMINI AI ASSISTANT"
            textSize = 14f; setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
        })
        geminiInfo.addView(TextView(this).apply {
            text = "Ngobrol, minta saran, dan cari cara terbaik mengolah media."
            textSize = 11f; setTextColor(0xFFB9C9EA.toInt()); setPadding(0, 4, 0, 0)
        })
        geminiCard.addView(geminiInfo, LinearLayout.LayoutParams(0, -2, 1f))
        geminiCard.addView(TextView(this).apply {
            text = "BUKA  ›"; textSize = 11f; setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF78E8FF.toInt())
        })
        parent.addView(geminiCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 14 })

        val intro = TextView(this).apply {
            text = "Pilih media, atur hasil, lalu tekan PROSES."
            textSize = 12f; setTextColor(0xFF9FB1CC.toInt()); setPadding(4, 0, 4, 12)
        }
        parent.addView(intro)
        val columns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val photoColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val videoColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun control(parentColumn: LinearLayout, label: String, color: Int, subtitle: String, action: () -> Unit) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                setPadding(7, 11, 7, 11)
                val selected = when (label) {
                    "KOMPRES FOTO" -> photoTask == "compress"
                    "CONVERT FOTO" -> photoTask == "convert"
                    "PERJELAS FOTO" -> photoTask == "enhance"
                    "HAPUS BACKGROUND" -> photoTask == "background"
                    "KOMPRES VIDEO" -> videoTask == "compress"
                    "PERJELAS VIDEO" -> videoTask == "enhance"
                    "STABILKAN VIDEO" -> videoTask == "stabilize"
                    "EKSTRAK AUDIO" -> videoTask == "audio"
                    else -> false
                }
                background = roundedBackground(if (selected) 0xFF075B50.toInt() else color, 14, if (selected) 0xFF42F5B3.toInt() else 0x665EDCFF)
                minimumHeight = 76
                isClickable = true; isFocusable = true
                setOnClickListener { action() }
            }
            card.addView(TextView(this).apply {
                val selected = when (label) {
                    "KOMPRES FOTO" -> photoTask == "compress"
                    "CONVERT FOTO" -> photoTask == "convert"
                    "PERJELAS FOTO" -> photoTask == "enhance"
                    "HAPUS BACKGROUND" -> photoTask == "background"
                    "KOMPRES VIDEO" -> videoTask == "compress"
                    "PERJELAS VIDEO" -> videoTask == "enhance"
                    "STABILKAN VIDEO" -> videoTask == "stabilize"
                    "EKSTRAK AUDIO" -> videoTask == "audio"
                    else -> false
                }
                text = if (selected) "✓  $label" else label
                textSize = 14f; maxLines = 2; gravity = android.view.Gravity.CENTER
                includeFontPadding = false; setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(0xFFFFFFFF.toInt())
            })
            card.addView(TextView(this).apply {
                text = subtitle; textSize = 10f; maxLines = 2; gravity = android.view.Gravity.CENTER
                includeFontPadding = false; setTextColor(0xFFE4EDFF.toInt()); setPadding(0, 4, 0, 0)
            })
            parentColumn.addView(card, LinearLayout.LayoutParams(-1, 78).apply { bottomMargin = 9 })
        }
        control(photoColumn, "PILIH FOTO", 0xFF0755A9.toInt(), "Tambah foto", { chooseFiles("image/*") })
        control(videoColumn, "PILIH VIDEO", 0xFF0755A9.toInt(), "Tambah video", { chooseFiles("video/*") })
        control(photoColumn, "KOMPRES FOTO", 0xFF008C72.toInt(), "Atur persen & estimasi", { showPhotoCompressionSettings() })
        control(videoColumn, "KOMPRES VIDEO", 0xFFB65B0A.toInt(), "Atur persen & estimasi", { showCompressionSettings() })
        control(photoColumn, "CONVERT FOTO", 0xFF7020C6.toInt(), "JPG • PNG • WEBP", { showPhotoFormatSettings() })
        control(photoColumn, "PERJELAS FOTO", 0xFFB31268.toInt(), "Atur peningkatan kualitas", { showPhotoEnhancementSettings() })
        control(videoColumn, "PERJELAS VIDEO", 0xFF087C9A.toInt(), "Pilih metode saat menekan PROSES", { videoTask = "enhance"; videoEnhancementMode = null; render(); toast("Jernihkan video ditambahkan. Tekan PROSES untuk memilih metode.") })
        control(videoColumn, "STABILKAN VIDEO", 0xFF145C9A.toInt(), "Kurangi guncangan kamera", { videoTask = "stabilize"; render(); toast("Stabilisasi video dipilih. Tekan PROSES untuk menjalankan.") })
        control(photoColumn, "HAPUS BACKGROUND", 0xFFB31268.toInt(), "Gunakan foto yang sudah dipilih", {
            photoTask = "background"
            render()
            toast("Tugas hapus background dipilih. Tekan PROSES untuk menjalankan.")
        })
        control(videoColumn, "EKSTRAK AUDIO", 0xFF087C9A.toInt(), "Gunakan video yang sudah dipilih", {
            videoTask = "audio"
            render()
            toast("Tugas ekstrak audio dipilih. Tekan PROSES untuk menjalankan.")
        })
        columns.addView(photoColumn, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 5 })
        columns.addView(videoColumn, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 5 })
        parent.addView(columns)

        val fileHeader = TextView(this).apply {
            text = "DAFTAR FILE TERPILIH"; textSize = 12f; letterSpacing = .08f
            setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(0xFF55DFF8.toInt())
            setPadding(4, 10, 4, 7)
        }
        parent.addView(fileHeader)
        selectedFilesView = TextView(this).apply {
            text = "Belum ada file dipilih"; textSize = 12f; setTextColor(0xFFE4EDFF.toInt())
            setPadding(12, 12, 12, 12); background = roundedBackground(0xFF131F39.toInt(), 14, 0xFF304A78.toInt())
        }
        parent.addView(selectedFilesView, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 10 })
        val process = neonButton("▶  PROSES") { startConfiguredProcessing() }
        process.textSize = 16f
        parent.addView(process, LinearLayout.LayoutParams(-1, 50).apply { topMargin = 8; bottomMargin = 10 })
        status = TextView(this).apply {
            text = "Siap memproses media"; textSize = 12f; setTextColor(0xFFB9C8E3.toInt())
            setPadding(4, 5, 4, 2)
        }
        parent.addView(status)
        progressLabel = TextView(this).apply {
            text = "Menunggu proses • 0%"; textSize = 11f; setTextColor(0xFF9FB1CC.toInt())
            setPadding(4, 4, 4, 5)
        }
        parent.addView(progressLabel)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF32DDF5.toInt())
        }
        parent.addView(progressBar, LinearLayout.LayoutParams(-1, 10).apply { bottomMargin = 8 })
        loadingSpinner = ProgressBar(this).apply { isIndeterminate = true; visibility = android.view.View.GONE }
        parent.addView(loadingSpinner, LinearLayout.LayoutParams(32, 32).apply {
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            bottomMargin = 6
        })
        val tools = TextView(this).apply {
            text = "Fitur tambahan: Hapus Background • Ekstrak Audio • Gemini AI • Folder Hasil"
            textSize = 10f; setTextColor(0xFF8FA4C2.toInt()); gravity = android.view.Gravity.CENTER
            setPadding(4, 8, 4, 8)
            setOnClickListener { currentPage = "tools"; render() }
        }
        parent.addView(tools)
        updateFileList()
    }

    private fun showPhotoFormatSettings() {
        val formats = arrayOf("JPG", "PNG", "WEBP")
        val current = when (photoOutputMime) { "image/png" -> 1; "image/webp" -> 2; else -> 0 }
        AlertDialog.Builder(this).setTitle("Format konversi foto")
            .setSingleChoiceItems(formats, current) { dialog, which ->
                photoOutputMime = when (which) { 1 -> "image/png"; 2 -> "image/webp"; else -> "image/jpeg" }
                photoTask = "convert"
                render()
                toast("Format foto dipilih: ${formats[which]}")
                dialog.dismiss()
            }.setNegativeButton("Batal", null).show()
    }

    private fun showPhotoEnhancementSettings() {
        val seek = SeekBar(this).apply { max = 90; progress = 55 }
        val value = TextView(this).apply { text = "Peningkatan 55%"; setTextColor(0xFF17243A.toInt()); textSize = 16f }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 12, 24, 4) }
        panel.addView(value); panel.addView(seek)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                value.text = "Peningkatan ${(progress + 10)}%"
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        AlertDialog.Builder(this).setTitle("Perjelas foto").setMessage("Atur tingkat peningkatan kualitas. Estimasi ukuran keluaran sekitar 1–3 MB per foto; hasil bergantung resolusi dan isi gambar.")
            .setView(panel).setNegativeButton("Batal", null)
            .setPositiveButton("Simpan pengaturan") { _, _ -> photoQuality = seek.progress + 10; photoTask = "enhance"; render() }
            .show()
    }

    private fun showVideoEnhancementModeDialog(onSelected: (String) -> Unit) {
        val options = arrayOf(
            "Offline saja — filter ringan, tanpa AI",
            "AI saja — belum diaktifkan pada tahap ini",
            "Keduanya (Hybrid) — offline dahulu, AI menyusul"
        )
        AlertDialog.Builder(this)
            .setTitle("Pilih metode jernihkan video")
            .setSingleChoiceItems(options, 0) { dialog, which ->
                when (which) {
                    0 -> { dialog.dismiss(); onSelected("offline") }
                    1 -> {
                        dialog.dismiss()
                        AlertDialog.Builder(this)
                            .setTitle("AI lokal belum tersedia")
                            .setMessage("Tahap ini memprioritaskan pemrosesan offline yang ringan dan aman. AI lokal belum diaktifkan agar aplikasi tidak memaksakan proses yang berisiko mengubah detail video atau membebani HP.")
                            .setPositiveButton("Mengerti", null).show()
                    }
                    2 -> { dialog.dismiss(); onSelected("hybrid") }
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun startConfiguredProcessing() {
        if (isProcessing) { toast("Proses sedang berjalan."); return }
        if (selectedFiles.isEmpty()) { toast("Pilih foto atau video terlebih dahulu."); return }
        if (outputFolder == null) {
            AlertDialog.Builder(this).setTitle("Folder hasil belum dipilih")
                .setMessage("Pilih folder tujuan agar file hasil dapat disimpan.")
                .setPositiveButton("Pilih folder") { _, _ -> chooseOutputFolder() }
                .setNegativeButton("Batal", null).show()
            return
        }
        val photos = selectedFiles.filter { mediaMimeType(it).startsWith("image/") }
        val videos = selectedFiles.filter { mediaMimeType(it).startsWith("video/") }
        if (photos.isEmpty() && videos.isEmpty()) { toast("Pilihan tidak berisi foto atau video."); return }
        if (videos.isNotEmpty() && videoTask == "enhance" && videoEnhancementMode == null) {
            showVideoEnhancementModeDialog { selectedMode ->
                videoEnhancementMode = selectedMode
                startConfiguredProcessing()
            }
            return
        }
        if (photos.isNotEmpty()) {
            when (photoTask) {
                "convert" -> processImages(photoOutputMime, 92, "_converted")
                "compress" -> processImages("image/jpeg", photoQuality, "_compressed")
                "enhance" -> enhancePhotosBatch()
                "background" -> removeBackgroundBatch()
            }
        }
        if (videos.isNotEmpty()) {
            when (videoTask) {
                "compress" -> startVideoCompression(videoReduction)
                "enhance" -> {
                    if (videoEnhancementMode == "offline" || videoEnhancementMode == "hybrid") startVideoEnhancementBatch()
                }
                "audio" -> extractAudioBatch()
                "stabilize" -> startVideoStabilizationBatch()
            }
        }
        if (photos.isEmpty() && videos.isEmpty()) toast("Tidak ada media yang sesuai.")
    }

    private fun buildPhotoPage(parent: LinearLayout) {
        sectionTitle(parent, "Kompres Foto", "Atur kualitas dan lihat estimasi sebelum memproses.")
        comparisonPanel(parent, "ASLI", "KOMPRES", "▧", "▧")
        actionPanel(parent, "Perbandingan ukuran", "Ukuran awal dan estimasi ukuran hasil akan dihitung dari foto yang dipilih.", "PILIH FOTO") { chooseFiles() }
        actionPanel(parent, "Kualitas kompresi", "Geser pengaturan kualitas untuk menyeimbangkan ukuran file dan ketajaman foto.", "ATUR & KOMPRES SEKARANG") { showPhotoCompressionSettings() }
        addAction(parent, "Konversi foto JPG") { processImages("image/jpeg") }
        addAction(parent, "Konversi foto PNG") { processImages("image/png") }
        addAction(parent, "Konversi foto WEBP") { processImages("image/webp",80) }
    }

    private fun buildVideoPage(parent: LinearLayout) {
        sectionTitle(parent, "Kompres Video", "Pratinjau perbandingan dan estimasi ukuran hasil.")
        comparisonPanel(parent, "VIDEO ASLI", "HASIL KOMPRES", "▶", "▶")
        actionPanel(parent, "Pilih video", "Pilih satu atau beberapa video. File asli tidak akan ditimpa.", "PILIH VIDEO") { chooseFiles() }
        actionPanel(parent, "Target kompresi", "Atur persentase pengurangan, bitrate, dan estimasi ukuran sebelum proses.", "ATUR KOMPRESI") { showCompressionSettings() }
        addAction(parent, "Ekstrak audio video ke M4A") { extractAudioBatch() }
    }

    private fun buildBackgroundPage(parent: LinearLayout) {
        sectionTitle(parent, "Hapus Background", "AI memisahkan subjek dari latar belakang.")
        comparisonPanel(parent, "SEBELUM", "SESUDAH", "🖼", "✂")
        actionPanel(parent, "Teknologi AI", "Berbasis Google ML Kit. Mendukung manusia, hewan, dan berbagai objek. Hasil PNG transparan.", "PILIH FOTO") { chooseFiles() }
        actionPanel(parent, "Pilih tugas", "Gunakan foto yang sudah dipilih di dashboard. Tekan PROSES untuk menjalankan penghapus background.", "PILIH TUGAS") {
            photoTask = "background"
            currentPage = "home"
            render()
            toast("Tugas hapus background dipilih. Tekan PROSES untuk menjalankan.")
        }
    }

    private fun buildHistoryPage(parent: LinearLayout) {
        val results = preferences.getStringSet("processed_results", emptySet())?.toList()?.sortedDescending().orEmpty()
        if (results.isEmpty()) {
            parent.addView(TextView(this).apply { text = "Belum ada hasil"; textSize = 14f; setTextColor(0xFF9FB1CC.toInt()); setPadding(8, 18, 8, 8) })
            return
        }
        results.forEach { name ->
            val item = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(14, 14, 14, 14); background = roundedBackground(0xFF131F39.toInt(), 16, 0xFF304A78.toInt()) }
            item.addView(TextView(this).apply { text = "▣"; textSize = 20f; setTextColor(0xFF4CE6F5.toInt()) })
            item.addView(TextView(this).apply { text = name; textSize = 13f; setTextColor(0xFFEAF2FF.toInt()); setPadding(12, 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
            parent.addView(item, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 8 })
        }
    }
    private fun buildToolsPage(parent: LinearLayout) {
        sectionTitle(parent, "Fitur tambahan", "Fitur ini tetap tersedia dan terpisah dari alur utama.")
        actionPanel(parent, "Hapus Background", "Gunakan foto yang sudah dipilih di dashboard. Pemrosesan dimulai setelah tombol PROSES ditekan.", "PILIH TUGAS") {
            photoTask = "background"
            currentPage = "home"
            render()
            toast("Tugas hapus background dipilih. Tekan PROSES untuk menjalankan.")
        }
        actionPanel(parent, "Ekstrak Audio", "Gunakan video yang sudah dipilih di dashboard. Pemrosesan dimulai setelah tombol PROSES ditekan.", "PILIH TUGAS") {
            videoTask = "audio"
            currentPage = "home"
            render()
            toast("Tugas ekstrak audio dipilih. Tekan PROSES untuk menjalankan.")
        }
        actionPanel(parent, "Gemini AI", "Atur API key milik sendiri dan pilihan model Gemini.", "PENGATURAN GEMINI") { showGeminiSettings() }
        actionPanel(parent, "Folder hasil", "Tentukan lokasi penyimpanan seluruh hasil pemrosesan.", "PILIH FOLDER HASIL") { chooseOutputFolder() }
        actionPanel(parent, "Folder sumber", "Tambahkan media dari folder yang dipilih ke daftar file.", "PILIH FOLDER SUMBER") { chooseSourceFolder() }
    }

    private fun buildSettingsPage(parent: LinearLayout) {
        actionPanel(parent, "Gemini AI", "API key dan pilihan model", "PENGATURAN GEMINI") { showGeminiSettings() }
        actionPanel(parent, "Folder hasil", "Lokasi penyimpanan media yang selesai diproses", "PILIH FOLDER HASIL") { chooseOutputFolder() }
    }

    private fun buildAboutPage(parent: LinearLayout) {
        addHero(parent)
        sectionTitle(parent, "Tentang Media Master Converter")
        actionPanel(parent, "Satu aplikasi, semua solusi media", "Konversi foto dan video, kompresi, peningkatan foto, penghapus background AI, serta ekstraksi audio. Pemrosesan dilakukan di perangkat untuk fitur offline yang didukung.", "MULAI GUNAKAN") { currentPage="home"; render() }
        parent.addView(TextView(this).apply { text="Versi aplikasi • Media Master Converter\nFile asli tidak ditimpa. Hasil disimpan di folder pilihan Anda."; textSize=12f; setTextColor(0xFFAFC1DF.toInt()); setPadding(6,12,6,12) })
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

    private fun chooseFiles(mimeFilter: String = "*/*") {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mimeFilter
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
                if (currentPage == "gemini") render()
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
            val entries = preferences.getStringSet("processed_results", emptySet())?.toMutableSet() ?: mutableSetOf()
            entries.add(outputName + " • " + java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date()))
            preferences.edit().putStringSet("processed_results", entries).apply()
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
            .setPositiveButton("Simpan pengaturan") { _, _ ->
                photoQuality = seek.progress + 10
                photoTask = "compress"
                render()
                toast("Pengaturan kompres foto disimpan. Tekan PROSES untuk menjalankan.")
            }.show()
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

    private data class VideoInfo(val durationMs: Long, val bitrate: Int, val sizeBytes: Long, val height: Int)

    private fun readVideoInfo(uri: Uri): VideoInfo {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(this, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val size = contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) it.getLong(0).coerceAtLeast(0L) else 0L
            } ?: 0L
            return VideoInfo(duration, bitrate, size, height)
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
        val infos = videos.map { uri -> runCatching { readVideoInfo(uri) }.getOrDefault(VideoInfo(0L, 0, 0L, 0)) }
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
            .setNegativeButton("Batal", null).setPositiveButton("Simpan pengaturan", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                videoReduction = compressionPercent
                videoTask = "compress"
                dialog.dismiss()
                render()
                toast("Pengaturan kompres video disimpan. Tekan PROSES untuk menjalankan.")
            }
        }
        dialog.show()
    }

    private fun startVideoEnhancementBatch() {
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        videoQueue = selectedFiles.filter { mediaMimeType(it).startsWith("video/") }
        if (videoQueue.isEmpty()) { toast("Pilih video terlebih dahulu."); return }
        videoIndex = 0
        videoSuccess = 0
        videoFailed = 0
        enhanceNextVideo()
    }

    private fun enhanceNextVideo() {
        if (videoIndex >= videoQueue.size) {
            val modeLabel = if (videoEnhancementMode == "hybrid") {
                "Hybrid tahap offline selesai. AI lokal belum diaktifkan pada tahap ini."
            } else {
                "Peningkatan offline selesai."
            }
            status.text = "$modeLabel Berhasil: $videoSuccess, gagal: $videoFailed. File asli tetap utuh."
            activeProcessor = null
            videoEnhancementMode = null
            return
        }

        val uri = videoQueue[videoIndex]
        val index = videoIndex + 1
        val temp = File(cacheDir, "mmc_enhanced_video_${System.nanoTime()}.mp4")
        setProgress((videoIndex * 100) / videoQueue.size, "Jernihkan video $index/${videoQueue.size}")

        activeProcessor = VideoProcessor(
            this,
            onComplete = { file ->
                executor.execute {
                    val base = displayName(uri).substringBeforeLast('.', "video")
                    val copied = copyToChosenFolder(
                        file,
                        "${base}_enhanced_$index.mp4",
                        "video/mp4"
                    )
                    file.delete()
                    runOnUiThread {
                        if (copied) videoSuccess++ else videoFailed++
                        videoIndex++
                        setProgress(videoIndex * 100 / videoQueue.size, "Jernihkan video $videoIndex/${videoQueue.size}")
                        enhanceNextVideo()
                    }
                }
            },
            onProgress = { filePercent ->
                val overall = ((videoIndex * 100) + filePercent) / videoQueue.size.coerceAtLeast(1)
                setProgress(overall, "Jernihkan video $index/${videoQueue.size}")
            },
            onError = { message ->
                temp.delete()
                videoFailed++
                videoIndex++
                runOnUiThread {
                    status.text = "Video $index gagal dijernihkan: $message"
                    enhanceNextVideo()
                }
            }
        )
        activeProcessor?.enhanceOfflineToMp4(uri, temp)
    }


    private fun startVideoStabilizationBatch() {
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        videoQueue = selectedFiles.filter { mediaMimeType(it).startsWith("video/") }
        if (videoQueue.isEmpty()) { toast("Pilih video terlebih dahulu."); return }
        videoIndex = 0
        videoSuccess = 0
        videoFailed = 0
        stabilizeNextVideo()
    }

    private fun stabilizeNextVideo() {
        if (videoIndex >= videoQueue.size) {
            status.text = "Stabilisasi selesai: " + videoSuccess + " berhasil, " + videoFailed + " gagal. File asli tetap aman."
            activeProcessor = null
            setProgress(100, "Stabilisasi video selesai")
            return
        }
        val uri = videoQueue[videoIndex]
        val index = videoIndex + 1
        val temp = File(cacheDir, "mmc_stabilized_video_" + System.nanoTime() + ".mp4")
        setProgress((videoIndex * 100) / videoQueue.size, "Analisis & stabilisasi video " + index + "/" + videoQueue.size)
        activeProcessor = VideoProcessor(
            this,
            onComplete = { file ->
                executor.execute {
                    val base = displayName(uri).substringBeforeLast('.', "video")
                    val copied = file.isFile && file.length() > 0L &&
                        copyToChosenFolder(file, base + "_stabilized_" + index + ".mp4", "video/mp4")
                    file.delete()
                    runOnUiThread {
                        if (copied) videoSuccess++ else videoFailed++
                        videoIndex++
                        stabilizeNextVideo()
                    }
                }
            },
            onProgress = { percent ->
                val overall = ((videoIndex * 100) + percent) / videoQueue.size.coerceAtLeast(1)
                setProgress(overall, "Stabilisasi video " + index + "/" + videoQueue.size)
            },
            onError = { message ->
                temp.delete()
                videoFailed++
                videoIndex++
                runOnUiThread {
                    status.text = "Stabilisasi video " + index + " gagal: " + message
                    stabilizeNextVideo()
                }
            }
        )
        activeProcessor?.stabilizeToMp4(uri, temp)
    }

    private fun startVideoCompression(reductionPercent: Int) {
        compressionPercent = reductionPercent
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        videoQueue = selectedFiles.filter { mediaMimeType(it).startsWith("video/") }
        if (videoQueue.isEmpty()) { toast("Pilih video terlebih dahulu."); return }
        videoIndex = 0
        videoSuccess = 0
        videoFailed = 0
        videoNotReduced = 0
        convertNextVideo()
    }

    private fun convertNextVideo() {
        if (videoIndex >= videoQueue.size) {
            status.text = if (videoNotReduced > 0) {
                "Kompresi selesai: $videoSuccess berhasil, $videoFailed gagal. $videoNotReduced file berhasil dibuat tetapi ukurannya tidak lebih kecil. File asli tetap aman."
            } else {
                "Kompresi selesai: $videoSuccess berhasil, $videoFailed gagal. File asli tetap aman."
            }
            activeProcessor = null
            setProgress(100, "Proses video selesai")
            return
        }

        val uri = videoQueue[videoIndex]
        val index = videoIndex + 1
        val temp = File(cacheDir, "mmc_video_${System.nanoTime()}.mp4")
        setProgress((videoIndex * 100) / videoQueue.size, "Kompres video $index/${videoQueue.size}")

        activeProcessor = VideoProcessor(
            this,
            onComplete = { file ->
                executor.execute {
                    val base = displayName(uri).substringBeforeLast('.', "video")
                    val originalSize = runCatching { readVideoInfo(uri).sizeBytes }.getOrDefault(0L)
                    val outputIsLarger = originalSize > 0L && file.length() >= originalSize
                    val validOutput = file.isFile && file.length() > 0L
                    val copied = validOutput && copyToChosenFolder(
                        file, "${base}_compressed_$index.mp4", "video/mp4"
                    )
                    file.delete()
                    runOnUiThread {
                        if (copied) {
                            videoSuccess++
                            if (outputIsLarger) videoNotReduced++
                        } else videoFailed++
                        videoIndex++
                        setProgress(videoIndex * 100 / videoQueue.size, "Video $videoIndex/${videoQueue.size}")
                        convertNextVideo()
                    }
                }
            },
            onProgress = { filePercent ->
                val overall = ((videoIndex * 100) + filePercent) / videoQueue.size.coerceAtLeast(1)
                runOnUiThread { setProgress(overall, "Kompres video $index/${videoQueue.size}") }
            },
            onError = { message ->
                temp.delete()
                videoFailed++
                videoIndex++
                runOnUiThread {
                    status.text = "Video $index gagal: $message"
                    convertNextVideo()
                }
            }
        )
        val targetBitrate = runCatching {
            estimatedTargetVideoBitrate(readVideoInfo(uri), compressionPercent)
        }.getOrDefault(800_000)
        val sourceHeight = runCatching { readVideoInfo(uri).height }.getOrDefault(0)
        activeProcessor?.convertToMp4(uri, temp, targetBitrate, if (sourceHeight > 720) 720 else null)
    }

    private fun extractAudioBatch() {
        if (isProcessing) { toast("Proses sedang berjalan."); return }
        if (selectedFiles.isEmpty()) { toast("Pilih video terlebih dahulu."); return }
        if (outputFolder == null) { toast("Pilih folder hasil terlebih dahulu."); return }
        audioQueue = selectedFiles.filter { mediaMimeType(it).startsWith("video/") }
        if (audioQueue.isEmpty()) { toast("Tidak ada video pada pilihan."); return }
        audioIndex = 0
        audioSuccess = 0
        audioFailed = 0
        isProcessing = true
        extractNextAudio()
    }

    private fun extractNextAudio() {
        if (audioIndex >= audioQueue.size) {
            status.text = "Ekstraksi audio selesai: $audioSuccess berhasil, $audioFailed gagal."
            setProgress(100, "Ekstraksi audio selesai")
            activeAudioProcessor = null
            isProcessing = false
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
        if (isProcessing) { toast("Proses sedang berjalan."); return }
        val images = selectedFiles.filter { mediaMimeType(it).startsWith("image/") }
        if (images.isEmpty()) { toast("Tidak ada foto pada pilihan."); return }
        isProcessing = true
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
                isProcessing = false
                setProgress(100, "Penghapusan background selesai")
                status.text = "AI penghapus background selesai: $success berhasil, $failed gagal. Mendukung manusia, hewan, dan objek; model diunduh saat pertama kali digunakan."
            }
        }
    }

    private fun buildGeminiChatPage(parent: LinearLayout) {
        sectionTitle(parent, "Gemini AI Assistant", "Asisten media yang terhubung langsung ke fitur Media Master.")
        if (preferences.getString("gemini_key", "").isNullOrBlank()) {
            actionPanel(parent, "Hubungkan Gemini", "Masukkan API key pribadi dan pilih model Gemini.", "PENGATURAN GEMINI") { showGeminiSettings() }
        }

        val chatCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 12, 12, 12)
            background = roundedBackground(0xFF0E172B.toInt(), 22, 0xFF29456E.toInt())
        }
        val chatArea = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (geminiMessages.isEmpty()) {
            chatArea.addView(TextView(this).apply {
                text = "Halo! Saya Gemini 👋\nPilih media atau tulis perintah, misalnya: Kompres video ini jadi 50%."
                textSize = 14f; setTextColor(0xFFE6EEFF.toInt()); setPadding(14, 14, 14, 14)
                background = roundedBackground(0xFF172440.toInt(), 17, 0xFF355783.toInt())
            })
        }
        geminiMessages.forEach { message ->
            val bubble = TextView(this).apply {
                text = message.second
                textSize = 13f; setTextColor(0xFFEAF2FF.toInt())
                setPadding(13, 11, 13, 11)
                background = roundedBackground(if (message.first == "user") 0xFF075B70.toInt() else 0xFF172440.toInt(), 16)
            }
            val wrapper = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = if (message.first == "user") android.view.Gravity.END else android.view.Gravity.START
                setPadding(0, 5, 0, 5)
                addView(bubble, LinearLayout.LayoutParams((resources.displayMetrics.widthPixels * .78f).toInt(), -2))
            }
            chatArea.addView(wrapper)
        }
        if (selectedFiles.isNotEmpty()) {
            chatArea.addView(TextView(this).apply {
                text = "Lampiran • \${selectedFiles.size} file"
                textSize = 11f; setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(0xFF73DFF5.toInt()); setPadding(4, 10, 4, 5)
            })
            val previews = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            selectedFiles.take(6).forEach { uri ->
                val mime = mediaMimeType(uri)
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(5, 5, 5, 5)
                    background = roundedBackground(0xFF172440.toInt(), 12, 0xFF385477.toInt())
                }
                val thumb = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    contentDescription = displayName(uri)
                }
                val lp = LinearLayout.LayoutParams(88, 76)
                if (mime.startsWith("image/")) {
                    try { contentResolver.openInputStream(uri)?.use { thumb.setImageBitmap(BitmapFactory.decodeStream(it)) } } catch (_: Exception) { }
                } else if (mime.startsWith("video/")) {
                    try {
                        val retriever = MediaMetadataRetriever()
                        retriever.setDataSource(this@MainActivity, uri)
                        thumb.setImageBitmap(retriever.getFrameAtTime(0))
                        retriever.release()
                    } catch (_: Exception) { }
                } else {
                    thumb.setImageResource(android.R.drawable.ic_media_play)
                    thumb.setBackgroundColor(0xFF253A5B.toInt())
                }
                tile.addView(thumb, lp)
                tile.addView(TextView(this).apply {
                    text = displayName(uri).take(16)
                    textSize = 9f; maxLines = 1; setTextColor(0xFFD8E5F8.toInt())
                })
                previews.addView(tile, LinearLayout.LayoutParams(98, -2).apply { marginEnd = 7 })
            }
            chatArea.addView(ScrollView(this).apply {
                isFillViewport = false
                addView(previews)
            }, LinearLayout.LayoutParams(-1, 112))
            if (selectedFiles.size > 6) {
                chatArea.addView(TextView(this).apply {
                    text = "+ \${selectedFiles.size - 6} file lainnya"
                    textSize = 10f; setTextColor(0xFFB9C8E3.toInt())
                })
            }
        }
        pendingGeminiAction?.let { action ->
            val params = action.optJSONObject("parameters") ?: JSONObject()
            chatArea.addView(TextView(this).apply {
                text = "Menjalankan: " + action.optString("summary") + "\n" + params.toString()
                textSize = 11f; setTextColor(0xFFB8F6E8.toInt()); setPadding(10, 9, 10, 9)
                background = roundedBackground(0xFF173B3A.toInt(), 12, 0xFF42DDB4.toInt())
            })
        }
        chatCard.addView(chatArea, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 10 })

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.BOTTOM
            setPadding(7, 7, 7, 7)
            background = roundedBackground(0xFF131F39.toInt(), 18, 0xFF405B8A.toInt())
        }
        val attach = TextView(this).apply {
            text = "＋"; textSize = 25f; gravity = android.view.Gravity.CENTER
            setTextColor(0xFF62E7FA.toInt())
            setOnClickListener { chooseFiles("*/*") }
        }
        composer.addView(attach, LinearLayout.LayoutParams(42, 46))
        val input = EditText(this).apply {
            hint = "Tulis perintah ke Gemini..."
            textSize = 14f; minLines = 1; maxLines = 4
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFF9FB1CC.toInt())
            setPadding(8, 8, 8, 8)
            background = null
        }
        composer.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        val send = TextView(this).apply {
            text = "➤"; textSize = 21f; gravity = android.view.Gravity.CENTER
            setTextColor(0xFF071321.toInt())
            background = roundedBackground(0xFF55E9FF.toInt(), 14)
        }
        composer.addView(send, LinearLayout.LayoutParams(44, 44))
        send.setOnClickListener {
            val userText = input.text.toString().trim()
            if (userText.isBlank() && selectedFiles.isEmpty()) {
                input.error = "Tulis perintah atau lampirkan media"
                return@setOnClickListener
            }
            val key = preferences.getString("gemini_key", "").orEmpty()
            val model = preferences.getString("gemini_model", "gemini-3.8-flash").orEmpty()
            if (key.isBlank()) { showGeminiSettings(); return@setOnClickListener }
            val messageText = userText.ifBlank { "Tolong analisis media yang saya lampirkan dan tanyakan apa yang ingin saya lakukan." }
            geminiMessages.add("user" to messageText)
            val history = geminiMessages.takeLast(16).joinToString("\n") {
                (if (it.first == "user") "Pengguna" else "Gemini") + ": " + it.second
            }
            val files = selectedFiles.map { displayName(it) + " (" + mediaMimeType(it) + ")" }
            input.isEnabled = false; send.isEnabled = false; send.text = "…"
            executor.execute {
                try {
                    val prompt = """
Kamu adalah Gemini Assistant di aplikasi Android Media Master Converter.
Balas HANYA JSON valid tanpa markdown.
Skema chat: {"type":"chat","message":"jawaban"}.
Skema aksi: {"type":"action","action":"nama_aksi","summary":"ringkasan","parameters":{...}}.
Whitelist aksi:
compress_photo {"quality": integer 10..95}
convert_photo {"format":"image/jpeg" atau "image/png" atau "image/webp"}
enhance_photo {"quality": integer 10..100}
remove_background {}
compress_video {"reduction": integer 10..85}
enhance_video {"mode":"offline"}
stabilize_video {}
extract_audio {}
Jika perintah jelas dan media cocok, keluarkan JSON action agar aplikasi langsung menjalankan mesin pemrosesan lokal. Jika belum jelas, tanyakan detailnya melalui type chat. Jangan pernah mengaku proses selesai sebelum aplikasi melakukannya. Gunakan Bahasa Indonesia.
File terpilih: \${files.joinToString("; ").ifBlank { "TIDAK ADA" }}
Percakapan:
\${history}
Pesan terbaru:
\${messageText}
""".trimIndent()
                    val raw = GeminiClient.generate(key, model, prompt)
                    val jsonText = raw.substringAfter("{", "").let { "{" + it.substringBeforeLast("}", "") + "}" }
                    val parsed = JSONObject(jsonText)
                    runOnUiThread {
                        if (!isFinishing) {
                            if (parsed.optString("type") == "action") {
                                val allowed = setOf("compress_photo","convert_photo","enhance_photo","remove_background","compress_video","enhance_video","stabilize_video","extract_audio")
                                if (parsed.optString("action") in allowed) {
                                    pendingGeminiAction = parsed
                                    executeGeminiAction()
                                    if (pendingGeminiAction == null) geminiMessages.add("assistant" to ("Perintah diteruskan ke pemrosesan aplikasi: " + parsed.optString("summary")))
                                } else geminiMessages.add("assistant" to "Aksi tersebut tidak didukung.")
                            } else geminiMessages.add("assistant" to parsed.optString("message", "Boleh jelaskan lagi kebutuhanmu?"))
                            render()
                        }
                    }
                } catch (error: Exception) {
                    runOnUiThread {
                        if (!isFinishing) {
                            geminiMessages.add("assistant" to ("Maaf, Gemini gagal merespons: " + (error.message ?: "Periksa koneksi dan API key.")))
                            render()
                        }
                    }
                }
            }
        }
        chatCard.addView(composer, LinearLayout.LayoutParams(-1, -2))
        parent.addView(chatCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 10 })
        parent.addView(TextView(this).apply {
            text = "Pengaturan API key dan model Gemini"
            textSize = 11f; gravity = android.view.Gravity.CENTER
            setTextColor(0xFF83DFF5.toInt()); setPadding(8, 8, 8, 8)
            setOnClickListener { showGeminiSettings() }
        })
    }

    private fun executeGeminiAction() {
        val action = pendingGeminiAction ?: return
        if (isProcessing) { toast("Masih ada proses yang berjalan."); return }
        val params = action.optJSONObject("parameters") ?: JSONObject()
        val actionName = action.optString("action")
        val photoAction = actionName in setOf("compress_photo","convert_photo","enhance_photo","remove_background")
        val matching = selectedFiles.filter { if (photoAction) mediaMimeType(it).startsWith("image/") else mediaMimeType(it).startsWith("video/") }
        if (matching.isEmpty()) { toast(if (photoAction) "Pilih foto terlebih dahulu." else "Pilih video terlebih dahulu."); return }
        selectedFiles = matching
        if (photoAction) {
            photoTask = when(actionName) {
                "compress_photo" -> "compress"
                "convert_photo" -> "convert"
                "enhance_photo" -> "enhance"
                else -> "background"
            }
            if (photoTask == "compress") photoQuality = params.optInt("quality",75).coerceIn(10,95)
            if (photoTask == "enhance") photoQuality = params.optInt("quality",65).coerceIn(10,100)
            if (photoTask == "convert") photoOutputMime = params.optString("format","image/jpeg").takeIf { it in setOf("image/jpeg","image/png","image/webp") } ?: "image/jpeg"
        } else {
            videoTask = when(actionName) {
                "compress_video" -> "compress"
                "enhance_video" -> "enhance"
                "stabilize_video" -> "stabilize"
                else -> "audio"
            }
            if (videoTask == "compress") {
                videoReduction = params.optInt("reduction",35).coerceIn(10,85)
                compressionPercent = videoReduction
            }
            if (videoTask == "enhance") videoEnhancementMode = "offline"
        }
        pendingGeminiAction = null
        currentPage = "home"
        render()
        toast("Gemini menerapkan perintah. Proses dimulai.")
        startConfiguredProcessing()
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
        selectedFilesView.text = if (names.isEmpty()) "Belum ada file dipilih." else "FILE TERPILIH (" + selectedFiles.size + ")\n" + names.joinToString("\n") + suffix
    }

    private fun setProgress(value: Int, label: String) {
        runOnUiThread {
            val percent = value.coerceIn(0, 100)
            progressBar.setProgress(percent, true)
            progressLabel.text = label + " • " + percent + "%"
            if (::loadingSpinner.isInitialized) {
                loadingSpinner.visibility = if (percent in 1..99) android.view.View.VISIBLE else android.view.View.GONE
            }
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
