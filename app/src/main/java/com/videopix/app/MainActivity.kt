package com.videopix.app

import android.app.Activity
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.MediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var sizes: TextView
    private lateinit var progress: ProgressBar
    private lateinit var chooseButton: Button
    private lateinit var videoButton: Button
    private val worker = Executors.newSingleThreadExecutor()

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) processSelected(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 48, 28, 28)
            setBackgroundColor(0xFFF8F7FC.toInt())
        }

        val title = TextView(this).apply {
            text = "VideoPix"
            textSize = 30f
            setTextColor(0xFF673AB7.toInt())
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "کاهش حجم عکس و ویدیو"
            textSize = 17f
            setTextColor(0xFF55515E.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 28)
        }
        chooseButton = Button(this).apply {
            text = "انتخاب عکس"
            setOnClickListener { picker.launch(arrayOf("image/*")) }
        }
        videoButton = Button(this).apply {
            text = "انتخاب ویدیو"
            setOnClickListener { picker.launch(arrayOf("video/*")) }
        }
        progress = ProgressBar(this).apply {
            visibility = View.GONE
        }
        status = TextView(this).apply {
            text = "یک فایل انتخاب کنید"
            textSize = 16f
            setTextColor(0xFF29252F.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 12)
        }
        sizes = TextView(this).apply {
            textSize = 16f
            setTextColor(0xFF29252F.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 8)
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(chooseButton)
        root.addView(videoButton)
        root.addView(progress)
        root.addView(status)
        root.addView(sizes)
        setContentView(root)
    }

    private fun processSelected(uri: Uri) {
        val mime = contentResolver.getType(uri).orEmpty()
        val before = querySize(uri)
        sizes.text = "حجم اولیه: ${formatSize(before)}"
        status.text = "در حال فشرده‌سازی..."
        chooseButton.isEnabled = false
        videoButton.isEnabled = false
        progress.visibility = View.VISIBLE

        if (mime.startsWith("image/")) {
            worker.execute { compressImage(uri, before) }
        } else if (mime.startsWith("video/")) {
            compressVideo(uri, before)
        } else {
            finishUi("فرمت فایل پشتیبانی نمی‌شود", null, null)
        }
    }

    private fun compressImage(uri: Uri, before: Long) {
        try {
            val bitmap = contentResolver.openInputStream(uri).use { input ->
                BitmapFactory.decodeStream(input) ?: error("خواندن تصویر ناموفق بود")
            }
            val output = File(cacheDir, "videopix_${System.currentTimeMillis()}.jpg")
            FileOutputStream(output).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 78, stream)
            }
            bitmap.recycle()
            val saved = saveToGallery(output, "image/jpeg", "VideoPix")
            val after = output.length()
            output.delete()
            runOnUiThread {
                finishUi(
                    if (saved != null) "عکس فشرده و ذخیره شد" else "ذخیره عکس ناموفق بود",
                    before,
                    after.takeIf { saved != null }
                )
            }
        } catch (e: Exception) {
            finishUi("خطا: ${e.message ?: "فشرده‌سازی انجام نشد"}", null, null)
        }
    }

    private fun compressVideo(uri: Uri, before: Long) {
        val output = File(cacheDir, "videopix_${System.currentTimeMillis()}.mp4")
        val transformer = Transformer.Builder(this)
            .setVideoMimeType("video/avc")
            .build()
        transformer.addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                val saved = saveToGallery(output, "video/mp4", "VideoPix")
                val after = output.length()
                output.delete()
                finishUi(
                    if (saved != null) "ویدیو فشرده و ذخیره شد" else "ذخیره ویدیو ناموفق بود",
                    before,
                    after.takeIf { saved != null }
                )
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                output.delete()
                finishUi("فشرده‌سازی ویدیو ناموفق بود: ${exportException.message ?: "خطای ناشناخته"}", null, null)
            }
        })
        try {
            transformer.startTransformation(MediaItem.fromUri(uri), output.absolutePath)
        } catch (e: Exception) {
            output.delete()
            finishUi("شروع فشرده‌سازی ناموفق بود: ${e.message}", null, null)
        }
    }

    private fun saveToGallery(file: File, mime: String, prefix: String): Uri? {
        return try {
            val collection = if (mime.startsWith("image/")) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "${prefix}_${System.currentTimeMillis()}.${if (mime.startsWith("image/")) "jpg" else "mp4"}")
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, if (mime.startsWith("image/")) Environment.DIRECTORY_PICTURES + "/VideoPix" else Environment.DIRECTORY_MOVIES + "/VideoPix")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(collection, values) ?: return null
            contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: return null
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            uri
        } catch (_: Exception) {
            null
        }
    }

    private fun querySize(uri: Uri): Long {
        return contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0).coerceAtLeast(0L) else 0L
        } ?: 0L
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "نامشخص"
        val mb = bytes / 1024.0 / 1024.0
        return if (mb >= 1.0) String.format(Locale.US, "%.2f مگابایت", mb)
        else String.format(Locale.US, "%.0f کیلوبایت", bytes / 1024.0)
    }

    private fun finishUi(message: String, before: Long?, after: Long?) {
        runOnUiThread {
            progress.visibility = View.GONE
            chooseButton.isEnabled = true
            videoButton.isEnabled = true
            status.text = message
            sizes.text = if (before != null && after != null) {
                "قبل: ${formatSize(before)}\nبعد: ${formatSize(after)}"
            } else if (before != null) {
                "حجم اولیه: ${formatSize(before)}"
            } else {
                ""
            }
        }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
