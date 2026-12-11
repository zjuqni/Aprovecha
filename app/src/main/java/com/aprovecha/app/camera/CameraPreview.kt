package com.aprovecha.app.camera

import android.annotation.SuppressLint
import android.graphics.RectF
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.TorchState
import androidx.camera.core.ZoomState
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aprovecha.app.domain.TextLine
import com.aprovecha.app.domain.barcodeText
import com.aprovecha.app.domain.gs1TradeCode
import com.aprovecha.app.domain.gtinKey
import com.aprovecha.app.ui.Primary
import com.aprovecha.app.ui.Secondary
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

@SuppressLint("MissingPermission")
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CameraPreview(mode: ScanMode, onCode: (String) -> Unit, onText: (List<TextLine>) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val main = remember(context) { ContextCompat.getMainExecutor(context) }
    val currentCode by rememberUpdatedState(onCode)
    val currentText by rememberUpdatedState(onText)
    val preview = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }
    var wide by rememberSaveable { mutableStateOf(false) }
    val currentWide by rememberUpdatedState(wide)
    var zoom by remember { mutableFloatStateOf(1f) }
    var zoomLimit by remember { mutableFloatStateOf(1f) }
    var changeZoom by remember { mutableStateOf<(() -> Unit)?>(null) }
    var ready by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var fault by remember { mutableStateOf<String?>(null) }
    var capture by remember { mutableStateOf<(() -> Unit)?>(null) }
    var turnTorch by remember { mutableStateOf<(() -> Unit)?>(null) }
    val failure = "No se pudo abrir la cámara. Puedes reintentar o escribir a mano."

    LifecycleResumeEffect(preview, mode, retry, lifecycleOwner = owner) {
        var active = true
        var accepted = false
        val controller = LifecycleCameraController(context)
        val barcode = if (mode == ScanMode.BARCODE) BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_ITF, Barcode.FORMAT_DATA_MATRIX,
                Barcode.FORMAT_QR_CODE, Barcode.FORMAT_CODE_128).build()
        ) else null
        val recognizer = if (mode == ScanMode.DATE) TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) else null
        val zoomObserver = Observer<ZoomState> { state ->
            if (active) {
                zoom = state.zoomRatio
                zoomLimit = state.maxZoomRatio
            }
        }
        val torchObserver = Observer<Int> { value -> if (active) torch = value == TorchState.ON }
        val cameraObserver = Observer<CameraState> { state ->
            if (active && state.error != null && state.type == CameraState.Type.CLOSED) fault = failure
        }
        var cameraInfo: androidx.camera.core.CameraInfo? = null
        fun observeCameraInfo() {
            val info = controller.cameraInfo ?: return
            if (info === cameraInfo) return
            cameraInfo?.cameraState?.removeObserver(cameraObserver)
            cameraInfo = info
            info.cameraState.observe(owner, cameraObserver)
            hasFlash = info.hasFlashUnit()
        }
        val stream = Observer<PreviewView.StreamState> { state ->
            if (active) {
                ready = state == PreviewView.StreamState.STREAMING
                if (ready) observeCameraInfo()
            }
        }
        fault = null
        changeZoom = { controller.setZoomRatio(if (zoom > 1.25f) 1f else minOf(2f, zoomLimit)) }
        turnTorch = {
            val action = controller.enableTorch(!torch)
            action.addListener({
                if (active) {
                    try {
                        action.get()
                    } catch (_: Exception) {
                        fault = "No se pudo cambiar la linterna."
                    }
                }
            }, main)
        }
        if (recognizer != null) capture = captureAction@{
            if (!active || !ready || reading || accepted) return@captureAction
            reading = true
            fault = null
            val started = try {
                takeDatePhoto(controller, preview, recognizer, main, currentWide) { result ->
                    if (active && !accepted) {
                        reading = false
                        if (result == null) {
                            fault = "No se pudo leer la captura. Vuelve a intentarlo."
                        } else {
                            accepted = true
                            currentText(result)
                        }
                    }
                }
            } catch (_: IllegalStateException) {
                false
            }
            if (!started) {
                reading = false
                fault = "La cámara todavía se está preparando. Intenta de nuevo."
            }
        }

        val initialized = controller.initializationFuture
        initialized.addListener(setup@{
            if (!active) return@setup
            try {
                initialized.get()
                controller.cameraSelector = when {
                    controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    controller.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> throw IllegalStateException("Sin cámara")
                }
                if (barcode != null) {
                    controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
                    controller.imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                    controller.setImageAnalysisAnalyzer(main, MlKitAnalyzer(
                        listOf(barcode), ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED, main,
                    ) { result ->
                        if (active && !accepted) {
                            val window = frame(preview.width.toFloat(), preview.height.toFloat(), mode)
                            val match = result.getValue(barcode).orEmpty().firstNotNullOfOrNull { item ->
                                if (item.boundingBox?.let { RectF.intersects(window, RectF(it)) } == true) item.tradeCode()
                                else null
                            }
                            if (match != null) {
                                accepted = true
                                controller.clearImageAnalysisAnalyzer()
                                currentCode(match)
                            } else if (result.getThrowable(barcode) != null) {
                                fault = "No se pudo analizar el código. Puedes escribirlo a mano."
                            }
                        }
                    })
                } else {
                    controller.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
                    controller.imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                }
                preview.previewStreamState.observe(owner, stream)
                preview.controller = controller
                controller.bindToLifecycle(owner)
                observeCameraInfo()
                controller.torchState.observe(owner, torchObserver)
                controller.zoomState.observe(owner, zoomObserver)
            } catch (_: Exception) {
                fault = failure
            }
        }, main)

        onPauseOrDispose {
            active = false
            capture = null
            turnTorch = null
            changeZoom = null
            zoom = 1f
            zoomLimit = 1f
            ready = false
            reading = false
            hasFlash = false
            torch = false
            preview.previewStreamState.removeObserver(stream)
            controller.torchState.removeObserver(torchObserver)
            controller.zoomState.removeObserver(zoomObserver)
            cameraInfo?.cameraState?.removeObserver(cameraObserver)
            controller.clearImageAnalysisAnalyzer()
            preview.controller = null
            controller.unbind()
            barcode?.close()
            recognizer?.close()
        }
    }

    Box(Modifier.fillMaxWidth().height(292.dp).clip(MaterialTheme.shapes.large).background(Color(0xFF181C16))) {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            val window = frame(size.width, size.height, mode, wide)
            val shade = Color.Black.copy(alpha = 0.48f)
            drawRect(shade, size = Size(size.width, window.top))
            drawRect(shade, Offset(0f, window.bottom), Size(size.width, size.height - window.bottom))
            drawRect(shade, Offset(0f, window.top), Size(window.left, window.height()))
            drawRect(shade, Offset(window.right, window.top), Size(size.width - window.right, window.height()))
            drawRoundRect(Color.White, Offset(window.left, window.top), Size(window.width(), window.height()),
                CornerRadius(10.dp.toPx()), style = Stroke(2.dp.toPx()))
        }
        if (!ready) Text(if (fault == null) "Abriendo cámara…" else "Cámara no disponible",
            Modifier.align(Alignment.Center), color = Color.White)
    }
    fault?.let {
        Text(it, color = MaterialTheme.colorScheme.error)
        if (!ready) Secondary("Reintentar cámara") { retry++ }
    }
    if (mode == ScanMode.DATE) {
        Primary(if (reading) "Leyendo…" else "Leer fecha", ready && !reading) { capture?.invoke() }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ wide = !wide }, enabled = !reading, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (wide) "Usar franja" else "Ampliar recuadro")
            }
            if (zoomLimit >= 1.5f) OutlinedButton({ changeZoom?.invoke() }, enabled = ready && !reading,
                modifier = Modifier.heightIn(min = 48.dp)) { Text(if (zoom > 1.25f) "Alejar a 1×" else "Acercar") }
        }
    }
    if (hasFlash) Secondary(if (torch) "Apagar linterna" else "Encender linterna", enabled = !reading) { turnTorch?.invoke() }
}

private fun Barcode.tradeCode(): String? {
    val raw = rawValue ?: return null
    return when (format) {
        Barcode.FORMAT_DATA_MATRIX -> gs1TradeCode(raw, allowUnmarkedElements = true)
        Barcode.FORMAT_QR_CODE, Barcode.FORMAT_CODE_128 -> gs1TradeCode(raw, allowUnmarkedElements = false)
        Barcode.FORMAT_ITF -> raw.takeIf { it.length == 14 && gtinKey(it) != null }
        else -> barcodeText(raw, compressedUpc = format == Barcode.FORMAT_UPC_E)
    }
}
