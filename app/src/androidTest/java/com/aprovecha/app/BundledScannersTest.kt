package com.aprovecha.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.aprovecha.app.camera.readSelectedDate
import com.aprovecha.app.camera.PhotoRegion
import com.aprovecha.app.camera.readPackagingText
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aprovecha.app.data.DEMO_YOGURT_BARCODE
import com.aprovecha.app.domain.LabelType
import com.aprovecha.app.domain.TextLine
import com.aprovecha.app.domain.PackageSize
import com.aprovecha.app.domain.Measure
import com.aprovecha.app.domain.packagingFields
import com.aprovecha.app.domain.parsePrintedDates
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class BundledScannersTest {
    @Test fun bundledBarcodeReadsDemoCodeFromImage() {
        // EAN-13 module pattern for the synthetic product 2000000000015, with quiet zones.
        val modules = "101" + "0001101" + "0001101" + "0100111" + "0100111" + "0001101" + "0100111" +
            "01010" + "1110010" + "1110010" + "1110010" + "1110010" + "1100110" + "1001110" + "101"
        val bitmap = Bitmap.createBitmap(575, 240, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val ink = Paint().apply { color = Color.BLACK }
        modules.forEachIndexed { index, module ->
            if (module == '1') canvas.drawRect(50f + index * 5, 35f, 55f + index * 5, 200f, ink)
        }
        val client = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13).build()
        )
        try {
            val result = Tasks.await(client.process(InputImage.fromBitmap(bitmap, 0)), 20, TimeUnit.SECONDS)
            assertEquals(DEMO_YOGURT_BARCODE, result.single().rawValue)
        } finally {
            client.close()
            bitmap.recycle()
        }
    }

    @Test fun syntheticExpiryDateCanBeReadFromAPhotoCrop() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("date-label-", ".png", context.cacheDir)
        val bitmap = Bitmap.createBitmap(1000, 640, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 64f
                typeface = Typeface.MONOSPACE
            }
            canvas.drawText("LOTE 1234", 130f, 125f, ink)
            canvas.drawText("CAD 18/01/27", 140f, 345f, ink)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

            val lines = withTimeout(30_000) {
                readSelectedDate(context, Uri.fromFile(file), PhotoRegion(.10f, .35f, .85f, .65f))
            }
            val candidate = parsePrintedDates(lines.orEmpty()).candidates.single()
            assertEquals(LocalDate.of(2027, 1, 18), candidate.date)
            assertEquals(LabelType.EXPIRY, candidate.type)
        } finally {
            bitmap.recycle()
            file.delete()
        }
    }

    @Test fun packagedNameAndNetContentsAreReadFromAnImage() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("package-", ".png", context.cacheDir)
        val bitmap = Bitmap.createBitmap(870, 400, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 56f }
            canvas.drawText("Leche entera", 38f, 98f, ink)
            canvas.drawText("Contenido neto 750 ml", 38f, 197f, ink)
            canvas.drawText("100 ml por porción", 38f, 280f, ink)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val lines = withTimeout(20_000) { readPackagingText(context, Uri.fromFile(file)) }
            val fields = packagingFields(lines.orEmpty()) { it.contains("Leche") }
            assertEquals(fields.toString(), "Leche entera", fields.names.firstOrNull())
            assertEquals(fields.toString(), listOf(PackageSize("750", Measure.ML)), fields.sizes)
        } finally {
            bitmap.recycle()
            file.delete()
        }
    }

    @Test fun bundledOcrReadsPrintedLabelFromImage() {
        val bitmap = Bitmap.createBitmap(900, 210, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 82f
            typeface = Typeface.MONOSPACE
        }
        canvas.drawText("CAD 18/01/27", 40f, 125f, ink)
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val result = Tasks.await(client.process(InputImage.fromBitmap(bitmap, 0)), 20, TimeUnit.SECONDS)
            val date = parsePrintedDates(result.textBlocks.flatMap { it.lines }.map { TextLine(it.text) }).candidates.single()
            assertEquals(LocalDate.of(2027, 1, 18), date.date)
            assertEquals(LabelType.EXPIRY, date.type)
        } finally {
            client.close()
            bitmap.recycle()
        }
    }
}
