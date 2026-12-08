package com.videopix.app

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RatingBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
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
    private lateinit var previewButton: Button
    private lateinit var enhanceCheck: CheckBox
    private var savedUri: Uri? = null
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
            setPadding(28, 36, 28, 28)
            setBackgroundColor(0xFFF8F7FC.toInt())
        }
        val title = TextView(this).apply {
            text = "VideoPix"
            textSize = 30f
            setTextColor(0xFF673AB7.toInt())
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "فشرده‌سازی و بهبود عکس و ویدیو"
            textSize = 16f
            setTextColor(0xFF55515E.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 10, 0, 24)
        }
        enhanceCheck = CheckBox(this).apply {
            text = "افزایش کیفیت ظاهری عکس"
            textSize = 15f
            isChecked = false
            setTextColor(0xFF29252F.toInt())
            contentDescription = "با بهبود ملایم کنتراست و رنگ عکس"
        }
        chooseButton = Button(this).apply {
            text = "انتخاب عکس"
            setOnClickListener { picker.launch(arrayOf("image/*")) }
        }
        videoButton = Button(this).apply {
            text = "انتخاب ویدیو"
            setOnClickListener { picker.launch(arrayOf("video/*")) }
        }
        progress = ProgressBar(this).apply { visibility = View.GONE }
        status = TextView(this).apply {
            text = "یک عکس یا ویدیو انتخاب کنید"
            textSize = 16f
            setTextColor(0xFF29252F.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 22, 0, 10)
        }
        sizes = TextView(this).apply {
            textSize = 15f
            setTextColor(0xFF29252F.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 16)
        }
        previewButton = Button(this).apply {
            text = "نمایش فایل ذخیره‌شده"
            visibility = View.GONE
            setOnClickListener { openSavedFile() }
        }
        root.addView(title)
        root.addView(subtitle)
        root.addView(enhanceCheck)
        root.addView(chooseButton)
        root.addView(videoButton)
        root.addView(progress)
        root.addView(status)
        root.addView(sizes)
        root.addView(previewButton)
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
    }

    private fun processSelected(uri: Uri) {
        val mime = contentResolver.getType(uri).orEmpty()
        val before = querySize(uri)
        savedUri = null
        previewButton.visibility = View.GONE
        sizes.text = "حجم اولیه: ${formatSize(before)}"
        status.text = "در حال پردازش..."
        setBusy(true)
        if (mime.startsWith("image/")) {
            val enhance = enhanceCheck.isChecked
            worker.execute { compressImage(uri, before, enhance) }
        } else if (mime.startsWith("video/")) {
            enhanceCheck.isChecked = false
            compressVideo(uri, before)
        } else {
            finishUi("فرمت فایل پشتیبانی نمی‌شود", null, null, null)
        }
    }

    private fun compressImage(uri: Uri, before: Long, enhance: Boolean) {
        var bitmap: Bitmap? = null
        try {
            bitmap = contentResolver.openInputStream(uri).use { input ->
                BitmapFactory.decodeStream(input) ?: error("خواندن تصویر ناموفق بود")
            }
            val outputBitmap = if (enhance) improveAppearance(bitmap) else bitmap
            val output = File(cacheDir, "videopix_${System.currentTimeMillis()}.jpg")
            FileOutputStream(output).use { stream ->
                outputBitmap.compress(Bitmap.CompressFormat.JPEG, if (enhance) 92 else 82, stream)
            }
            if (outputBitmap !== bitmap) outputBitmap.recycle()
            bitmap.recycle()
            bitmap = null
            val after = output.length()
            val saved = saveToGallery(output, "image/jpeg", "VideoPix")
            output.delete()
            runOnUiThread {
                finishUi(
                    if (saved != null) "عکس با موفقیت ذخیره شد" else "ذخیره عکس ناموفق بود",
                    before, after.takeIf { saved != null }, saved
                )
            }
        } catch (e: Exception) {
            bitmap?.recycle()
            finishUi("خطا در پردازش عکس: ${e.message ?: "خطای ناشناخته"}", null, null, null)
        }
    }

    // Mild contrast and color enhancement improves appearance; it cannot recreate lost image detail.
    private fun improveAppearance(source: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val matrix = ColorMatrix().apply {
            set(floatArrayOf(
                1.08f, 0f, 0f, 0f, 2f,
                0f, 1.08f, 0f, 0f, 2f,
                0f, 0f, 1.08f, 0f, 2f,
                0f, 0f, 0f, 1f, 0f
            ))
            postConcat(ColorMatrix().apply { setSaturation(1.04f) })
        }
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }

    private fun compressVideo(uri: Uri, before: Long) {
        val output = File(cacheDir, "videopix_${System.currentTimeMillis()}.mp4")
        val transformer = Transformer.Builder(this)
            .setVideoMimeType("video/avc")
            .build()
        transformer.addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                val after = output.length()
                val saved = saveToGallery(output, "video/mp4", "VideoPix")
                output.delete()
                finishUi(
                    if (saved != null) "ویدیو با موفقیت ذخیره شد" else "ذخیره ویدیو ناموفق بود",
                    before, after.takeIf { saved != null }, saved
                )
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                output.delete()
                finishUi("فشرده‌سازی ویدیو ناموفق بود: ${exportException.message ?: "خطای ناشناخته"}", null, null, null)
            }
        })
        try {
            transformer.startTransformation(MediaItem.fromUri(uri), output.absolutePath)
        } catch (e: Exception) {
            output.delete()
            finishUi("شروع فشرده‌سازی ناموفق بود: ${e.message}", null, null, null)
        }
    }

    private fun saveToGallery(file: File, mime: String, prefix: String): Uri? {
        var uri: Uri? = null
        return try {
            val isImage = mime.startsWith("image/")
            val collection = if (isImage) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val extension = if (isImage) "jpg" else "mp4"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "${prefix}_${System.currentTimeMillis()}.$extension")
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, if (isImage) Environment.DIRECTORY_PICTURES + "/VideoPix" else Environment.DIRECTORY_MOVIES + "/VideoPix")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            uri = contentResolver.insert(collection, values) ?: return null
            contentResolver.openOutputStream(uri!!)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: throw IllegalStateException("باز کردن فایل خروجی ناموفق بود")
            val completed = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            contentResolver.update(uri!!, completed, null, null)
            uri
        } catch (_: Exception) {
            uri?.let { contentResolver.delete(it, null, null) }
            null
        }
    }

    private fun openSavedFile() {
        val uri = savedUri ?: return
        val mime = contentResolver.getType(uri) ?: "*/*"
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "برنامه‌ای برای نمایش این فایل پیدا نشد", Toast.LENGTH_LONG).show()
        }
    }

    private fun showRatingPrompt() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 4)
        }
        content.addView(TextView(this).apply {
            text = "از VideoPix راضی بودید؟ به برنامه امتیاز بدهید"
            textSize = 16f
        })
        val rating = RatingBar(this).apply {
            numStars = 5
            stepSize = 1f
            rating = 5f
        }
        content.addView(rating)
        android.app.AlertDialog.Builder(this)
            .setTitle("امتیاز به VideoPix")
            .setView(content)
            .setPositiveButton("ثبت امتیاز") { _, _ ->
                Toast.makeText(this, "ممنون از امتیاز شما: ${rating.rating.toInt()} ستاره", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("بعداً", null)
            .show()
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

    private fun setBusy(busy: Boolean) {
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        chooseButton.isEnabled = !busy
        videoButton.isEnabled = !busy
        enhanceCheck.isEnabled = !busy
    }

    private fun finishUi(message: String, before: Long?, after: Long?, outputUri: Uri?) {
        runOnUiThread {
            setBusy(false)
            status.text = message
            savedUri = outputUri
            previewButton.visibility = if (outputUri != null) View.VISIBLE else View.GONE
            sizes.text = if (before != null && after != null) {
                "حجم قبل: ${formatSize(before)}\nحجم بعد: ${formatSize(after)}\nمحل ذخیره: پوشه VideoPix در گالری"
            } else ""
            if (outputUri != null) showRatingPrompt()
        }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
