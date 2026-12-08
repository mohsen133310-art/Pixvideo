package com.videopix.app

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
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
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RatingBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.effect.Presentation
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import java.io.FileOutputStream
import android.media.MediaMetadataRetriever
import java.util.Locale
import java.util.concurrent.Executors

@UnstableApi
class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var sizes: TextView
    private lateinit var progress: ProgressBar
    private lateinit var photoButton: Button
    private lateinit var videoButton: Button
    private lateinit var previewButton: Button
    private lateinit var reduceButton: Button
    private lateinit var enhanceButton: Button
    private lateinit var lightButton: Button
    private lateinit var mediumButton: Button
    private lateinit var strongButton: Button
    private var savedUri: Uri? = null
    private var mode = Mode.REDUCE
    private var strength = Strength.MEDIUM
    private val worker = Executors.newSingleThreadExecutor()

    private enum class Mode { REDUCE, ENHANCE }
    private enum class Strength { LIGHT, MEDIUM, STRONG }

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
            setPadding(dp(20), dp(26), dp(20), dp(30))
            setBackgroundColor(Color.rgb(13, 16, 30))
        }

        fun label(text: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView =
            TextView(this).apply {
                this.text = text
                textSize = size
                setTextColor(color)
                gravity = Gravity.CENTER
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(dp(4), dp(5), dp(4), dp(5))
            }

        fun panel(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(25, 30, 49))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.rgb(48, 55, 82))
            }
            elevation = dp(2).toFloat()
        }

        fun actionButton(text: String, color: Int): Button = Button(this).apply {
            this.text = text
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(15).toFloat()
            }
            minHeight = dp(54)
            stateListAnimator = null
        }

        root.addView(label("VideoPix", 32f, Color.rgb(195, 170, 255), true))
        root.addView(label("فشرده‌سازی آسان عکس و ویدیو", 15f, Color.rgb(190, 197, 215)))
        root.addView(label("مدیریت کیفیت و حجم فایل‌ها", 12f, Color.rgb(132, 143, 170)))

        val modePanel = panel()
        modePanel.addView(label("چه کاری می‌خواهی انجام بدهی؟", 17f, Color.WHITE, true))
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        enhanceButton = actionButton("✨ افزایش کیفیت", 0xFF59418A.toInt())
        reduceButton = actionButton("📦 کاهش حجم", 0xFF16745F.toInt())
        modeRow.addView(enhanceButton, LinearLayout.LayoutParams(0, dp(54), 1f).apply { setMargins(dp(3), dp(5), dp(5), dp(3)) })
        modeRow.addView(reduceButton, LinearLayout.LayoutParams(0, dp(54), 1f).apply { setMargins(dp(5), dp(5), dp(3), dp(3)) })
        modePanel.addView(modeRow)
        root.addView(modePanel, matchWrap())

        val strengthPanel = panel()
        strengthPanel.addView(label("شدت فشرده‌سازی", 16f, Color.WHITE, true))
        strengthPanel.addView(label("در حالت کاهش حجم، شدت بیشتر یعنی فایل کوچک‌تر و افت کیفیت بیشتر.", 12f, 0xFFB9C1D1.toInt()))
        val levels = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        lightButton = actionButton("کم", 0xFF34394C.toInt())
        mediumButton = actionButton("متوسط", 0xFF34394C.toInt())
        strongButton = actionButton("زیاد", 0xFF34394C.toInt())
        listOf(lightButton, mediumButton, strongButton).forEach { button ->
            levels.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                setMargins(dp(3), dp(4), dp(3), dp(3))
            })
        }
        strengthPanel.addView(levels)
        root.addView(strengthPanel, matchWrap())

        val filePanel = panel()
        filePanel.addView(label("انتخاب فایل برای پردازش", 17f, Color.WHITE, true))
        filePanel.addView(label("نوع فایل را انتخاب کن؛ فقط فرمت‌های پشتیبانی‌شده نمایش داده می‌شوند.", 12f, 0xFFB9C1D1.toInt()))
        val fileRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        photoButton = actionButton("🖼 عکس", 0xFF4C3B78.toInt())
        videoButton = actionButton("🎬 ویدیو", 0xFF315E70.toInt())
        fileRow.addView(photoButton, LinearLayout.LayoutParams(0, dp(58), 1f).apply { setMargins(dp(3), dp(5), dp(5), dp(3)) })
        fileRow.addView(videoButton, LinearLayout.LayoutParams(0, dp(58), 1f).apply { setMargins(dp(5), dp(5), dp(3), dp(3)) })
        filePanel.addView(fileRow)
        root.addView(filePanel, matchWrap())

        val resultPanel = panel()
        resultPanel.addView(label("گزارش پردازش", 17f, Color.WHITE, true))
        progress = ProgressBar(this).apply { visibility = View.GONE }
        status = label("انتخاب فعلی در دسترس نیست", 14f, 0xFFDCE2F0.toInt())
        sizes = label("حجم اولیه: —\nحجم نهایی: —\nمیزان کاهش حجم: —", 13f, 0xFFB9C1D1.toInt())
        previewButton = actionButton("نمایش فایل ذخیره‌شده", 0xFF48536D.toInt())
        previewButton.visibility = View.GONE
        resultPanel.addView(progress)
        resultPanel.addView(status)
        resultPanel.addView(sizes)
        resultPanel.addView(previewButton, matchWrap())
        root.addView(resultPanel, matchWrap())

        root.addView(label("عکس: PNG · JPG · JPEG · WEBP     |     ویدیو: MP4", 11f, 0xFF929BB0.toInt()))
        enhanceButton.setOnClickListener { mode = Mode.ENHANCE; refreshMode() }
        reduceButton.setOnClickListener { mode = Mode.REDUCE; refreshMode() }
        lightButton.setOnClickListener { strength = Strength.LIGHT; refreshMode() }
        mediumButton.setOnClickListener { strength = Strength.MEDIUM; refreshMode() }
        strongButton.setOnClickListener { strength = Strength.STRONG; refreshMode() }
        photoButton.setOnClickListener { picker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) }
        videoButton.setOnClickListener { picker.launch(arrayOf("video/mp4")) }

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.rgb(13, 16, 30))
            isFillViewport = true
            addView(root)
        })
        refreshMode()
    }

    private fun refreshMode() {
        enhanceButton.alpha = if (mode == Mode.ENHANCE) 1f else 0.72f
        reduceButton.alpha = if (mode == Mode.REDUCE) 1f else 0.72f
        val selected = 0xFF7051B8.toInt()
        val idle = 0xFF34394C.toInt()
        lightButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(if (strength == Strength.LIGHT) selected else idle))
        mediumButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(if (strength == Strength.MEDIUM) selected else idle))
        strongButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(if (strength == Strength.STRONG) selected else idle))
        val enabled = mode == Mode.REDUCE
        lightButton.isEnabled = enabled
        mediumButton.isEnabled = enabled
        strongButton.isEnabled = enabled
        status.text = if (mode == Mode.REDUCE) "شدت فشرده‌سازی را انتخاب کن و فایل را وارد کن" else "فایل را برای خروجی با تنظیمات کیفیت بالاتر انتخاب کن"
    }

    private fun processSelected(uri: Uri) {
        val mime = contentResolver.getType(uri).orEmpty().lowercase(Locale.US)
        val before = querySize(uri)
        savedUri = null
        previewButton.visibility = View.GONE
        sizes.text = "حجم اولیه: ${formatSize(before)}"
        status.text = "در حال پردازش..."
        setBusy(true)
        if (mime.startsWith("image/")) {
            worker.execute { compressImage(uri, before, mode == Mode.ENHANCE, strength) }
        } else if (mime == "video/mp4" || mime.startsWith("video/")) {
            compressVideo(uri, before, mode, strength)
        } else {
            finishUi("این فرمت پشتیبانی نمی‌شود", null, null, null)
        }
    }

    private fun compressImage(uri: Uri, before: Long, enhance: Boolean, level: Strength) {
        var bitmap: Bitmap? = null
        try {
            bitmap = contentResolver.openInputStream(uri).use { input ->
                BitmapFactory.decodeStream(input) ?: error("خواندن تصویر ناموفق بود")
            }
            val outputBitmap = if (enhance) improveAppearance(bitmap) else bitmap
            val output = File(cacheDir, "videopix_${System.currentTimeMillis()}.jpg")
            val quality = if (enhance) 95 else when (level) {
                Strength.LIGHT -> 82
                Strength.MEDIUM -> 68
                Strength.STRONG -> 50
            }
            FileOutputStream(output).use { stream ->
                outputBitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            }
            if (outputBitmap !== bitmap) outputBitmap.recycle()
            bitmap.recycle()
            bitmap = null
            val after = output.length()
            val saved = saveToGallery(output, "image/jpeg", "VideoPix")
            output.delete()
            runOnUiThread {
                val note = if (!enhance && after >= before && before > 0) "عکس تبدیل شد، اما به دلیل فشرده‌بودن فایل اصلی حجم کمتر نشد" else "عکس با موفقیت پردازش و ذخیره شد"
                finishUi(if (saved != null) note else "ذخیره عکس ناموفق بود", before, after.takeIf { saved != null }, saved)
            }
        } catch (e: Exception) {
            bitmap?.recycle()
            finishUi("خطا در پردازش عکس: ${e.message ?: "خطای ناشناخته"}", null, null, null)
        }
    }

    private fun improveAppearance(source: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val matrix = ColorMatrix().apply {
            set(floatArrayOf(
                1.06f, 0f, 0f, 0f, 2f,
                0f, 1.06f, 0f, 0f, 2f,
                0f, 0f, 1.06f, 0f, 2f,
                0f, 0f, 0f, 1f, 0f
            ))
            postConcat(ColorMatrix().apply { setSaturation(1.04f) })
        }
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }

    private fun compressVideo(uri: Uri, before: Long, selectedMode: Mode, level: Strength) {
        val output = File(cacheDir, "videopix_${System.currentTimeMillis()}.mp4")
        try {
            val targetHeight = when {
                selectedMode == Mode.ENHANCE -> 0
                level == Strength.LIGHT -> 720
                level == Strength.MEDIUM -> 540
                else -> 400
            }
            val bitrate = when {
                selectedMode == Mode.ENHANCE -> 4_000_000
                level == Strength.LIGHT -> 1_800_000
                level == Strength.MEDIUM -> 1_000_000
                else -> 550_000
            }
            val encoderFactory = DefaultEncoderFactory.Builder(this)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
                .build()
            val sourceHeight = readVideoHeight(uri)
            val safeTargetHeight = if (targetHeight > 0 && sourceHeight > 0) minOf(sourceHeight, targetHeight) else targetHeight
            val transformer = Transformer.Builder(this)
                .setVideoMimeType("video/avc")
                .setEncoderFactory(encoderFactory)
                .build()
            val videoEffects = if (safeTargetHeight > 0 && sourceHeight > safeTargetHeight) {
                listOf(Presentation.createForHeight(safeTargetHeight))
            } else {
                emptyList()
            }
            val editedItem = EditedMediaItem.Builder(MediaItem.fromUri(uri))
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
            transformer.addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    val after = output.length()
                    val saved = saveToGallery(output, "video/mp4", "VideoPix")
                    output.delete()
                    val message = if (saved == null) "ذخیره ویدیو ناموفق بود"
                    else if (selectedMode == Mode.REDUCE && before > 0 && after >= before) "ویدیو تبدیل شد، اما حجم آن کمتر نشد؛ فایل اصلی احتمالاً از قبل فشرده بوده است"
                    else "ویدیو با موفقیت پردازش و ذخیره شد"
                    finishUi(message, before, after.takeIf { saved != null }, saved)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    output.delete()
                    finishUi("فشرده‌سازی ویدیو ناموفق بود: ${exportException.message ?: "خطای ناشناخته"}", null, null, null)
                }
            })
            transformer.start(editedItem, output.absolutePath)
        } catch (e: Exception) {
            output.delete()
            finishUi("شروع فشرده‌سازی ناموفق بود: ${e.message}", null, null, null)
        }
    }

    private fun readVideoHeight(uri: Uri): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        } catch (_: Exception) {
            0
        } finally {
            retriever.release()
        }
    }

    private fun saveToGallery(file: File, mime: String, prefix: String): Uri? {
        var uri: Uri? = null
        return try {
            val isImage = mime.startsWith("image/")
            val collection = if (isImage) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val extension = if (isImage) "jpg" else "mp4"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "${prefix}_${System.currentTimeMillis()}.$extension")
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, if (isImage) Environment.DIRECTORY_PICTURES + "/VideoPix" else Environment.DIRECTORY_MOVIES + "/VideoPix")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }
            uri = contentResolver.insert(collection, values) ?: return null
            contentResolver.openOutputStream(uri!!)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: throw IllegalStateException("باز کردن فایل خروجی ناموفق بود")
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                val completed = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                contentResolver.update(uri!!, completed, null, null)
            }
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
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: Exception) {
            Toast.makeText(this, "برنامه‌ای برای نمایش این فایل پیدا نشد", Toast.LENGTH_LONG).show()
        }
    }

    private fun showRatingPrompt() {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 12, 24, 4) }
        content.addView(TextView(this).apply { text = "از VideoPix راضی بودید؟ به برنامه امتیاز بدهید"; textSize = 16f })
        val rating = RatingBar(this).apply { numStars = 5; stepSize = 1f; this.rating = 5f }
        content.addView(rating)
        android.app.AlertDialog.Builder(this).setTitle("امتیاز به VideoPix").setView(content)
            .setPositiveButton("ثبت امتیاز") { _, _ ->
                Toast.makeText(this, "ممنون از امتیاز شما: ${rating.rating.toInt()} ستاره", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("بعداً", null).show()
    }

    private fun querySize(uri: Uri): Long =
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0).coerceAtLeast(0L) else 0L
        } ?: 0L

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "نامشخص"
        val mb = bytes / 1024.0 / 1024.0
        return if (mb >= 1.0) String.format(Locale.US, "%.2f مگابایت", mb)
        else String.format(Locale.US, "%.0f کیلوبایت", bytes / 1024.0)
    }

    private fun setBusy(busy: Boolean) {
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        photoButton.isEnabled = !busy
        videoButton.isEnabled = !busy
        reduceButton.isEnabled = !busy
        enhanceButton.isEnabled = !busy
        lightButton.isEnabled = !busy && mode == Mode.REDUCE
        mediumButton.isEnabled = !busy && mode == Mode.REDUCE
        strongButton.isEnabled = !busy && mode == Mode.REDUCE
    }

    private fun finishUi(message: String, before: Long?, after: Long?, outputUri: Uri?) {
        runOnUiThread {
            setBusy(false)
            status.text = message
            savedUri = outputUri
            previewButton.visibility = if (outputUri != null) View.VISIBLE else View.GONE
            sizes.text = if (before != null && after != null) {
                val reduction = if (before > 0L) (((before - after).toDouble() / before.toDouble()) * 100.0).coerceAtLeast(0.0) else 0.0
                "حجم اولیه: ${formatSize(before)}\nحجم نهایی: ${formatSize(after)}\nمیزان کاهش حجم: ${String.format(Locale.US, "%.1f", reduction)}٪\nمحل ذخیره: پوشه VideoPix"
            } else "حجم اولیه: —\nحجم نهایی: —\nمیزان کاهش حجم: —"
            if (outputUri != null) showRatingPrompt()
        }
    }

    private fun matchWrap() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
        setMargins(0, dp(5), 0, dp(5))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
