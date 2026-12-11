package com.aprovecha.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import androidx.core.graphics.scale
import com.aprovecha.app.domain.TextLine
import com.aprovecha.app.domain.parsePrintedDates
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MAX_LONG_EDGE = 2560
private val imageWork = Dispatchers.Default.asExecutor()

internal data class PhotoRegion(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun crop(bitmap: Bitmap): Bitmap {
        val x = (left * bitmap.width).roundToInt().coerceIn(0, bitmap.width - 1)
        val y = (top * bitmap.height).roundToInt().coerceIn(0, bitmap.height - 1)
        val width = (right * bitmap.width).roundToInt().coerceIn(x + 1, bitmap.width) - x
        val height = (bottom * bitmap.height).roundToInt().coerceIn(y + 1, bitmap.height) - y
        return Bitmap.createBitmap(bitmap, x, y, width, height).also { if (it !== bitmap) bitmap.recycle() }
    }
}

internal fun Bitmap.rotateForReading(degrees: Int): Bitmap {
    if (degrees % 360 == 0) return this
    val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true).also { if (it !== this) recycle() }
}

private fun recognizeText(
    bitmap: Bitmap,
    recognizer: TextRecognizer,
    result: (List<TextLine>?) -> Unit,
) {
    val operation = try {
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
    } catch (_: RuntimeException) {
        result(null)
        return
    }
    operation.addOnCompleteListener(imageWork) { task ->
        val lines = if (task.isSuccessful) task.result.textBlocks.flatMap { it.lines }.map { line ->
            val box = line.boundingBox
            TextLine(line.text, box?.left ?: 0, box?.top ?: 0, box?.right ?: 0, box?.bottom ?: 0)
        } else null
        result(lines)
    }
}

/** Owns [input] and preserves competing dates from independent image passes for confirmation. */
internal fun readDateImage(
    input: Bitmap,
    rotation: Int,
    recognizer: TextRecognizer,
    callback: Executor,
    done: (List<TextLine>?) -> Unit,
) {
    val source = input.rotateForReading(rotation)
    val lines = mutableListOf<TextLine>()
    var pass = 0
    var read = false

    fun capture(bitmap: Bitmap, dispose: Boolean = bitmap !== source, next: (List<TextLine>) -> Unit) {
        recognizeText(bitmap, recognizer) { result ->
            if (dispose) bitmap.recycle()
            if (result != null) {
                read = true
                lines.addAll(result.map { it.copy(pass = pass) })
            }
            pass++
            next(result.orEmpty())
        }
    }

    fun finish() {
        source.recycle()
        callback.execute { done(lines.takeIf { read }) }
    }

    fun enhance(target: Bitmap) {
        capture(contrastCopy(target)) {
            val strongDate = parsePrintedDates(lines).candidates.any { !it.needsConfirmation(java.time.LocalDate.now()) }
            val lightInk = if (strongDate) null else contrastCopy(target, invert = true)
            if (target !== source) target.recycle()
            if (lightInk == null) finish() else capture(lightInk) { finish() }
        }
    }

    capture(source) { original ->
        val closeUp = labelCrop(source, original)
        fun focused() {
            if (closeUp == null) enhance(source)
            else capture(closeUp, dispose = false) { enhance(closeUp) }
        }
        val edge = maxOf(source.width, source.height)
        if (edge < 850) {
            val factor = (1440f / edge).coerceAtMost(4f)
            capture(source.scale((source.width * factor).roundToInt(), (source.height * factor).roundToInt())) { focused() }
        } else focused()
    }
}

private val printedDateHint = Regex("""[0-9]{2,4}\s*[a-z]{1,9}\s*[0-9]{1,2}|[0-9]{1,4}\s*[/.-]\s*[0-9]{1,2}""", RegexOption.IGNORE_CASE)
private val expiryHint = Regex("""\b(?:exp\w*|venc\w*|cad\w*|best\s+before|use\s+by)\b""", RegexOption.IGNORE_CASE)

private fun labelCrop(source: Bitmap, lines: List<TextLine>): Bitmap? {
    val visible = lines.filter { it.right > it.left && it.bottom > it.top }
    val anchor = visible.lastOrNull { printedDateHint.containsMatchIn(it.text) && expiryHint.containsMatchIn(it.text) }
        ?: visible.lastOrNull { printedDateHint.containsMatchIn(it.text) }
        ?: visible.firstOrNull { expiryHint.containsMatchIn(it.text) }
        ?: return null
    val height = anchor.bottom - anchor.top
    val width = anchor.right - anchor.left
    val area = Rect(anchor.left, anchor.top, anchor.right, anchor.bottom)
    visible.filter {
        abs(it.top - anchor.top) <= height * 9 &&
            it.right >= anchor.left - width && it.left <= anchor.right + width
    }.forEach { area.union(it.left, it.top, it.right, it.bottom) }
    area.inset(-height, -(height * 2))
    if (!area.intersect(0, 0, source.width, source.height) || area.width() >= source.width * .9f) return null
    val crop = Bitmap.createBitmap(source, area.left, area.top, area.width(), area.height())
    val scale = (1480f / maxOf(crop.width, crop.height)).coerceIn(1f, 4f)
    return crop.scale((crop.width * scale).toInt(), (crop.height * scale).toInt())
        .also { if (it !== crop) crop.recycle() }
}

private fun contrastCopy(bitmap: Bitmap, invert: Boolean = false): Bitmap {
    val sourcePixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(sourcePixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val tones = IntArray(256)
    sourcePixels.indices.forEach { i ->
        val rgba = sourcePixels[i]
        val level = ((rgba shr 16 and 255) * 77 + (rgba shr 8 and 255) * 150 + (rgba and 255) * 29) shr 8
        sourcePixels[i] = level
        tones[level]++
    }
    val clipped = (sourcePixels.size / 100).coerceAtLeast(1)
    var cumulative = 0
    val low = tones.indices.first { cumulative += tones[it]; cumulative >= clipped }
    cumulative = 0
    val high = tones.indices.reversed().first { cumulative += tones[it]; cumulative >= clipped }
    val span = (high - low).coerceAtLeast(48)
    sourcePixels.indices.forEach { i ->
        val mapped = ((sourcePixels[i] - low) * 255 / span).coerceIn(0, 255)
        val gray = if (invert) 255 - mapped else mapped
        sourcePixels[i] = (255 shl 24) or (gray shl 16) or (gray shl 8) or gray
    }
    return Bitmap.createBitmap(sourcePixels, bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
}

internal fun boundedBitmap(bitmap: Bitmap): Bitmap {
    val longest = maxOf(bitmap.width, bitmap.height)
    if (longest <= MAX_LONG_EDGE) return bitmap
    return bitmap.scale((bitmap.width * MAX_LONG_EDGE / longest).coerceAtLeast(1),
        (bitmap.height * MAX_LONG_EDGE / longest).coerceAtLeast(1)).also { if (it !== bitmap) bitmap.recycle() }
}

internal fun decodeSelectedImage(context: Context, uri: Uri, maxEdge: Int = MAX_LONG_EDGE): Bitmap? {
    val resolver = context.contentResolver
    return if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, image, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val size = image.size
            val edge = maxOf(size.width, size.height)
            if (edge > maxEdge) decoder.setTargetSize(
                (size.width * maxEdge / edge).coerceAtLeast(1),
                (size.height * maxEdge / edge).coerceAtLeast(1),
            )
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val edge = maxOf(bounds.outWidth, bounds.outHeight)
        val sample = ((edge + maxEdge - 1) / maxEdge).coerceAtLeast(1)
        resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }?.let(::boundedBitmap)
    }
}

internal suspend fun readSelectedDate(
    context: Context,
    uri: Uri,
    region: PhotoRegion? = null,
    rotation: Int = 0,
): List<TextLine>? = readPhoto(context, uri) { bitmap, recognizer, done ->
    val rotated = bitmap.rotateForReading(rotation)
    val selected = region?.crop(rotated) ?: rotated
    readDateImage(selected, 0, recognizer, imageWork, done)
}

internal suspend fun readPackagingText(context: Context, uri: Uri): List<TextLine>? = readPhoto(context, uri) { bitmap, recognizer, done ->
    recognizeText(bitmap, recognizer) { lines ->
        bitmap.recycle()
        done(lines)
    }
}

private suspend fun readPhoto(
    context: Context,
    uri: Uri,
    process: (Bitmap, TextRecognizer, (List<TextLine>?) -> Unit) -> Unit,
): List<TextLine>? = suspendCancellableCoroutine { continuation ->
    Dispatchers.IO.asExecutor().execute {
        val bitmap = try {
            decodeSelectedImage(context, uri)
        } catch (_: java.io.IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
        if (bitmap == null || !continuation.isActive) {
            bitmap?.recycle()
            if (continuation.isActive) continuation.resume(null)
            return@execute
        }
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        process(bitmap, recognizer) { result ->
            recognizer.close()
            if (continuation.isActive) continuation.resume(result)
        }
    }
}
