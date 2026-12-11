package com.aprovecha.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.aprovecha.app.R
import com.aprovecha.app.camera.CameraPreview
import com.aprovecha.app.camera.ScanMode
import com.aprovecha.app.data.LookupResult
import com.aprovecha.app.data.ProductSuggestion
import com.aprovecha.app.data.ProductSource
import com.aprovecha.app.domain.*
import java.time.LocalDate

typealias ScannerContent = @Composable (ScanMode, String, (String) -> Unit, (List<TextLine>) -> Unit, () -> Unit) -> Unit

@Composable
fun ScannerScreen(
    mode: ScanMode,
    existingCode: String,
    code: (String) -> Unit,
    text: (List<TextLine>) -> Unit,
    back: () -> Unit,
) {
    val context = LocalContext.current
    val permission = Manifest.permission.CAMERA
    fun allowed() = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(allowed()) }
    var requested by rememberSaveable { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var rawCode by rememberSaveable { mutableStateOf(existingCode) }
    var selectedPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        selectedPhoto = uri?.toString()
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        requested = true
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = allowed() }
    LaunchedEffect(Unit) {
        if (!granted && !requested && !manual && selectedPhoto == null) {
            requested = true
            request.launch(permission)
        }
    }

    selectedPhoto?.let { photo ->
        DatePhotoEditor(photo.toUri(), text) { selectedPhoto = null }
        return
    }

    Page {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppIcon(if (mode == ScanMode.DATE) R.drawable.ic_scan_text else R.drawable.ic_scan_barcode,
                modifier = Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
            Title(if (mode == ScanMode.DATE) "Escanear fecha" else "Escanear código")
        }
        if (manual) {
            val value = barcodeText(rawCode)
            FoodField("Código de barras", rawCode,
                if (rawCode.isNotBlank() && value == null) "Escribe los 8, 12, 13 o 14 dígitos del código." else null,
                KeyboardType.Number) { rawCode = it.take(14) }
            Primary("Buscar producto", value != null) { value?.let(code) }
            Secondary("Volver a la cámara") { manual = false }
            Secondary("Volver al formulario", onClick = back)
            return@Page
        }
        Text(if (mode == ScanMode.DATE) "Coloca la línea de la fecha en el recuadro y toca el texto para enfocar."
            else "Coloca el código de barras del envase dentro del recuadro.")
        if (granted) {
            CameraPreview(mode, onCode = code, onText = text)
        } else if (requested) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(R.drawable.ic_camera_off)
                Text("La cámara necesita permiso. Puedes continuar escribiendo a mano.")
            }
            Secondary("Permitir cámara") { request.launch(permission) }
        }
        if (mode == ScanMode.DATE) {
            Secondary("Recortar una foto") {
                photoPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
        Secondary("Escribir a mano") { if (mode == ScanMode.BARCODE) manual = true else back() }
    }
}

@Composable
fun ReviewDateScreen(reading: DateReading?, repeat: () -> Unit, back: () -> Unit, confirm: (LocalDate, LabelType) -> Unit) {
    val candidates = reading?.candidates.orEmpty()
    val partialDates = reading?.missingYear.orEmpty().takeIf { candidates.isEmpty() }.orEmpty()
    val today = LocalDate.now()
    var partial by rememberSaveable { mutableIntStateOf(if (partialDates.size == 1) 0 else -1) }
    var year by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableIntStateOf(
        if (candidates.singleOrNull()?.let { !it.needsConfirmation(today) } == true) 0 else -1,
    ) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var showText by rememberSaveable { mutableStateOf(false) }
    var date by rememberSaveable { mutableStateOf(candidates.singleOrNull()?.date?.formText().orEmpty()) }
    var type by rememberSaveable {
        mutableStateOf(candidates.singleOrNull()?.type ?: partialDates.singleOrNull()?.type ?: LabelType.UNKNOWN)
    }
    val suppliedYear = year.toIntOrNull()?.takeIf { year.length == 4 && it in 1900..2199 }
    val dateValue = if (manual) readManualDate(date) else candidates.getOrNull(selected)?.date
        ?: suppliedYear?.let { partialDates.getOrNull(partial)?.withYear(it) }
    Page {
        Title("Revisar fecha")
        if (candidates.isEmpty() && partialDates.isNotEmpty() && !manual) {
            Section("Completa el año")
            Text("Confirma el mes y el día. Escribe el año si lo puedes verificar en el envase.")
            Choice("Día y mes", partial, listOf(-1) + partialDates.indices, { index ->
                partialDates.getOrNull(index)?.let { "${it.day}/${it.month} · ${it.notation}" } ?: "Elige la fecha"
            }) { index ->
                partial = index
                type = partialDates.getOrNull(index)?.type ?: LabelType.UNKNOWN
            }
            FoodField("Año (AAAA)", year,
                if (year.length == 4 && partial >= 0 && dateValue == null) "Revisa el año y la fecha." else null,
                KeyboardType.Number) { year = it.filter(Char::isDigit).take(4) }
        } else if (candidates.isEmpty() && !manual) {
            Text(if (reading == null) "Repite la captura para volver a ver la lectura."
                else "No pudimos aislar una fecha válida. Vuelve al escáner y encuadra solo la línea impresa, o usa el recorte de una foto.")
        } else if (candidates.isNotEmpty()) {
            Section(if (candidates.size > 1) "Elige la fecha de la etiqueta" else "Comprueba la fecha de la etiqueta")
            if (candidates.any { it.notation?.contains("año") == true }) Text("Comprueba cuál es el día y cuál es el mes en el envase.")
            else if (candidates.size > 1) Text("Se encontraron varias fechas. Elige la que aparece junto a la caducidad o el consumo preferente.")
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                candidates.forEachIndexed { index, candidate ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .selectable(selected == index && !manual, role = Role.RadioButton) {
                                selected = index
                                date = candidate.date.formText()
                                type = candidate.type
                                manual = false
                            }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected == index && !manual, onClick = null, modifier = Modifier.padding(end = 12.dp))
                        Column {
                            Text(candidate.date.display(), style = MaterialTheme.typography.titleMedium)
                            Text(candidate.type.label)
                            candidate.notation?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                            if (candidate.unusualYear(today)) Text("Año poco habitual. Compáralo con el envase.",
                                color = MaterialTheme.colorScheme.tertiary)
                            else if (candidate.corrected) Text("Lectura dudosa. Compárala con el envase.",
                                color = MaterialTheme.colorScheme.tertiary)
                            Text(candidate.source, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        if (manual) {
            FoodField("Fecha de etiqueta (DD/MM/AAAA)", date,
                if (date.isNotBlank() && dateValue == null) "Escribe una fecha válida." else null, KeyboardType.Ascii) {
                date = it.take(10)
            }
        }
        if (dateValue != null || manual) {
            Choice("Tipo de etiqueta", type, LabelType.entries, { it.label }) { type = it }
        }
        if (candidates.isNotEmpty() || partialDates.isNotEmpty() || manual) {
            Primary("Confirmar fecha", enabled = dateValue != null) { dateValue?.let { confirm(it, type) } }
        }
        Secondary("Volver al escáner", onClick = repeat)
        if (reading?.fragments?.isNotEmpty() == true) {
            TextButton({ showText = !showText }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (showText) "Ocultar texto leído" else "Ver texto leído")
            }
            if (showText) {
                reading.fragments.take(12).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (reading.excluded.isNotEmpty()) Text("Se omitieron fechas marcadas como fabricación o lote.")
            }
        }
        if (!manual) Secondary(if (candidates.isEmpty()) "Escribir a mano" else "Corregir a mano") {
            if (date.isBlank()) date = dateValue?.formText().orEmpty()
            manual = true
        }
        LabelCalendarButton(dateValue ?: today) { selectedDate ->
            date = selectedDate.formText()
            manual = true
        }
        Secondary("Volver al formulario", onClick = back)
    }
}

sealed interface CodeStatus {
    data object Idle : CodeStatus
    data object Loading : CodeStatus
    data object ReadyToSave : CodeStatus
    data class Resolved(val result: LookupResult) : CodeStatus
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CodeSummary(
    draft: FoodDraft,
    status: CodeStatus,
    retry: () -> Unit,
    apply: (ProductSuggestion) -> Unit,
    pick: () -> Unit,
    photograph: () -> Unit,
    forget: () -> Unit,
) {
    if (draft.barcode.isBlank()) return
    val resolved = (status as? CodeStatus.Resolved)?.result
    val hasName = when (resolved) {
        is LookupResult.Found -> resolved.suggestion.name != null
        is LookupResult.Partial -> resolved.suggestion.name != null
        else -> false
    }
    val fallback = status != CodeStatus.Loading && status != CodeStatus.ReadyToSave && !hasName
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Código: ${draft.barcode}", style = MaterialTheme.typography.labelLarge)
            when (status) {
                CodeStatus.Idle -> Text("Completa la ficha para guardar este código en tu cocina.")
                CodeStatus.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                CodeStatus.ReadyToSave -> Text("Al guardar, este código quedará vinculado al producto en tu cocina.")
                is CodeStatus.Resolved -> when (val result = status.result) {
                    is LookupResult.Found -> SuggestedProduct(result.suggestion, false, draft, apply)
                    is LookupResult.Partial -> SuggestedProduct(result.suggestion, true, draft, apply)
                    LookupResult.Missing -> Text("Este código aún no tiene ficha en los catálogos disponibles.")
                    LookupResult.Offline -> Text("Sin conexión. Puedes guardar el producto a mano.")
                    LookupResult.Temporary -> Text("El catálogo en línea no respondió.")
                    LookupResult.Limited -> Text("El catálogo en línea está ocupado.")
                }
            }
            if (fallback) {
                Text("Identifica el producto una vez. La próxima vez podrás recuperarlo con el mismo código, incluso sin conexión.")
                FilledTonalButton(pick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    AppIcon(R.drawable.ic_shopping_basket, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Vincular con alimento")
                }
                OutlinedButton(photograph, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    AppIcon(R.drawable.ic_scan_text, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Leer nombre y contenido del envase")
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (status == CodeStatus.Idle || resolved == LookupResult.Offline || resolved == LookupResult.Temporary ||
                    resolved == LookupResult.Limited) {
                    TextButton(retry, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (status == CodeStatus.Idle) "Consultar código" else "Reintentar consulta")
                    }
                }
                if (status != CodeStatus.Loading) {
                    TextButton(forget, modifier = Modifier.heightIn(min = 48.dp)) { Text("Quitar código") }
                }
            }

        }
    }
}

@Composable
private fun SuggestedProduct(suggestion: ProductSuggestion, partial: Boolean, draft: FoodDraft, apply: (ProductSuggestion) -> Unit) {
    val description = listOfNotNull(suggestion.name, suggestion.brand).joinToString(" · ")
    Text(when {
        suggestion.local != null -> "Producto de tu cocina."
        suggestion.source == ProductSource.REGIONAL_INDEX -> "Encontrado en el catálogo regional sin conexión."
        suggestion.source == ProductSource.USDA_INDEX -> "Encontrado en el catálogo USDA sin conexión."
        partial -> "Open Food Facts tiene datos incompletos."
        else -> "Producto encontrado en Open Food Facts."
    })
    if (suggestion.local == null) {
        val source = if (suggestion.source == ProductSource.USDA_INDEX) "USDA FoodData Central · CC0" else "Open Food Facts · ODbL"
        Text(source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (description.isNotBlank()) Text(description)
    suggestion.size?.let { Text("Envase: ${it.label()}") }
    val suggested = suggestedName(suggestion)
    if (suggested != null && (suggested != draft.name || suggestion.size != null && draft.packageSize != suggestion.size ||
            suggestion.photo != null && draft.photo == null)) Secondary("Usar datos sugeridos") { apply(suggestion) }
}

internal fun suggestedName(suggestion: ProductSuggestion): String? {
    val name = suggestion.name ?: return suggestion.brand
    val brand = suggestion.brand
    if (brand == null) return name
    val printedName = normalize(name)
    val printedBrand = normalize(brand)
    if (printedBrand.contains(printedName) || printedName.startsWith("$printedBrand ") ||
        printedName.startsWith("$printedBrand,")) return name
    return "$name · $brand"
}
