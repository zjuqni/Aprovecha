package com.aprovecha.app.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.RectF
import androidx.annotation.OptIn
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.camera.view.TransformExperimental
import androidx.camera.view.transform.CoordinateTransform
import androidx.camera.view.transform.ImageProxyTransformFactory
import com.aprovecha.app.domain.TextLine
import com.google.mlkit.vision.text.TextRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import java.util.concurrent.Executor
import kotlin.math.ceil
import kotlin.math.floor

enum class ScanMode { BARCODE, DATE }

internal fun frame(width: Float, height: Float, mode: ScanMode, wide: Boolean = false): RectF {
    val halfHeight = height * when {
        mode == ScanMode.BARCODE -> .23f
        wide -> .29f
        else -> .13f
    }
    return RectF(width * .065f, height * .5f - halfHeight, width * .935f, height * .5f + halfHeight)
}

@OptIn(TransformExperimental::class)
internal fun takeDatePhoto(
    controller: LifecycleCameraController,
    preview: PreviewView,
    recognizer: TextRecognizer,
    main: Executor,
    wide: Boolean,
    result: (List<TextLine>?) -> Unit,
): Boolean {
    val source = preview.outputTransform ?: return false
    val region = frame(preview.width.toFloat(), preview.height.toFloat(), ScanMode.DATE, wide)
    controller.takePicture(Dispatchers.Default.asExecutor(), object : ImageCapture.OnImageCapturedCallback() {
        override fun onCaptureSuccess(image: ImageProxy) {
            val rotation = image.imageInfo.rotationDegrees
            val bitmap = image.use {
                try {
                    val destination = ImageProxyTransformFactory().getOutputTransform(image)
                    CoordinateTransform(source, destination).mapRect(region)
                    crop(image, region)
                } catch (_: RuntimeException) {
                    null
                } catch (_: java.io.IOException) {
                    null
                }
            }
            if (bitmap == null) {
                main.execute { result(null) }
                return
            }
            readDateImage(boundedBitmap(bitmap), rotation, recognizer, main, result)
        }

        override fun onError(exception: ImageCaptureException) {
            main.execute { result(null) }
        }
    })
    return true
}

@Suppress("DEPRECATION")
private fun crop(image: ImageProxy, region: RectF): Bitmap? {
    val width = image.width
    val height = image.height
    val area = Rect(
        floor(region.left).toInt().coerceIn(0, width),
        floor(region.top).toInt().coerceIn(0, height),
        ceil(region.right).toInt().coerceIn(0, width),
        ceil(region.bottom).toInt().coerceIn(0, height),
    )
    if (!area.intersect(image.cropRect) || area.isEmpty) return null
    if (image.format == ImageFormat.JPEG) {
        val bytes = image.planes.first().buffer.duplicate().apply { rewind() }.let { buffer ->
            ByteArray(buffer.remaining()).also(buffer::get)
        }
        val decoder = BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false) ?: return null
        return try {
            decoder.decodeRegion(area, BitmapFactory.Options())
        } finally {
            decoder.recycle()
        }
    }
    val full = image.toBitmap()
    return try {
        Bitmap.createBitmap(full, area.left, area.top, area.width(), area.height()).also {
            if (it !== full) full.recycle()
        }
    } catch (failure: RuntimeException) {
        full.recycle()
        throw failure
    }
}
