package com.aprovecha.app.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aprovecha.app.camera.PhotoRegion
import com.aprovecha.app.camera.decodeSelectedImage
import com.aprovecha.app.camera.readSelectedDate
import com.aprovecha.app.camera.rotateForReading
import com.aprovecha.app.domain.TextLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private val startingRegion = PhotoRegion(.07f, .34f, .93f, .66f)
private val regionSaver = listSaver<PhotoRegion, Float>(
    save = { listOf(it.left, it.top, it.right, it.bottom) },
    restore = { PhotoRegion(it[0], it[1], it[2], it[3]) },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DatePhotoEditor(uri: Uri, complete: (List<TextLine>) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var region by rememberSaveable(uri, stateSaver = regionSaver) { mutableStateOf(startingRegion) }
    var rotation by rememberSaveable(uri) { mutableIntStateOf(0) }
    var reading by remember { mutableStateOf(false) }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(uri, rotation) {
        image = null
        loading = true
        val decoded = withContext(Dispatchers.IO) {
            try {
                decodeSelectedImage(context, uri, maxEdge = 1100)?.rotateForReading(rotation)
            } catch (_: java.io.IOException) {
                null
            } catch (_: RuntimeException) {
                null
            }
        }
        image = decoded
        loading = false
        error = decoded == null
    }

    fun read(selected: PhotoRegion?) {
        if (reading) return
        reading = true
        error = false
        scope.launch {
            val result = readSelectedDate(context, uri, selected, rotation)
            reading = false
            if (result == null) error = true else complete(result)
        }
    }

    BackHandler(enabled = !reading, onBack = close)
    Page {
        Title("Aislar la fecha")
        Text("Arrastra sobre la línea impresa. Si ves EXP, VTO o CAD, inclúyelo en el recorte.")
        val preview = image
        if (preview != null) {
            CropPreview(preview, region, reading) { region = it }
            var controls by rememberSaveable { mutableStateOf(false) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton({
                    rotation = (rotation + 90) % 360
                    region = startingRegion
                }, enabled = !reading, modifier = Modifier.heightIn(min = 48.dp)) { Text("Girar 90°") }
                TextButton({ controls = !controls }, enabled = !reading,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text(if (controls) "Ocultar ajuste" else "Ajustar franja") }
            }
            if (controls) {
                Text("Posición vertical", style = MaterialTheme.typography.labelLarge)
                val halfHeight = (region.bottom - region.top) / 2f
                Slider((region.top + halfHeight).coerceIn(halfHeight, 1f - halfHeight), { center ->
                    region = region.copy(top = center - halfHeight, bottom = center + halfHeight)
                }, valueRange = halfHeight..(1f - halfHeight), enabled = !reading && halfHeight < .5f)
                Text("Altura del recorte", style = MaterialTheme.typography.labelLarge)
                Slider((region.bottom - region.top).coerceIn(.07f, .97f), { height ->
                    val center = ((region.top + region.bottom) / 2f).coerceIn(height / 2f, 1f - height / 2f)
                    region = region.copy(top = center - height / 2f, bottom = center + height / 2f)
                }, valueRange = .07f.. .97f, enabled = !reading)
            }
        } else if (loading) CircularProgressIndicator()
        if (error) Text("No se pudo leer la imagen. Prueba con otra foto.", color = MaterialTheme.colorScheme.error)
        Primary(if (reading) "Leyendo…" else "Leer recorte", preview != null && !reading) { read(region) }
        Secondary("Leer foto completa", preview != null && !reading) { read(null) }
        Secondary("Volver al escáner", enabled = !reading, onClick = close)
    }
}

@Composable
private fun CropPreview(bitmap: Bitmap, region: PhotoRegion, locked: Boolean, changed: (PhotoRegion) -> Unit) {
    val latest by rememberUpdatedState(changed)
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val aspect = bitmap.width.toFloat() / bitmap.height
    BoxWithConstraints(Modifier.fillMaxWidth().height(294.dp), contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth, maxHeight * aspect)
        Box(Modifier.width(width).height(width / aspect)) {
            Image(image, contentDescription = "Foto de la etiqueta", modifier = Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize().pointerInput(bitmap, locked) {
                if (locked) return@pointerInput
                var start = Offset.Zero
                detectDragGestures(onDragStart = { start = it }) { change, _ ->
                    change.consume()
                    val end = change.position
                    if (abs(end.x - start.x) >= size.width * .07f && abs(end.y - start.y) >= size.height * .07f) {
                        latest(PhotoRegion(
                            (minOf(start.x, end.x) / size.width).coerceIn(0f, .93f),
                            (minOf(start.y, end.y) / size.height).coerceIn(0f, .93f),
                            (maxOf(start.x, end.x) / size.width).coerceIn(.07f, 1f),
                            (maxOf(start.y, end.y) / size.height).coerceIn(.07f, 1f),
                        ))
                    }
                }
            }) {
                val left = size.width * region.left
                val right = size.width * region.right
                val top = size.height * region.top
                val bottom = size.height * region.bottom
                val shade = Color.Black.copy(alpha = .58f)
                drawRect(shade, size = Size(size.width, top))
                drawRect(shade, Offset(0f, bottom), Size(size.width, size.height - bottom))
                drawRect(shade, Offset(0f, top), Size(left, bottom - top))
                drawRect(shade, Offset(right, top), Size(size.width - right, bottom - top))
                drawRect(Color.White, Offset(left, top), Size(right - left, bottom - top), style = Stroke(2.dp.toPx()))
            }
        }
    }
}
