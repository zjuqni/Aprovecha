package com.aprovecha.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.annotation.DrawableRes
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aprovecha.app.R
import com.aprovecha.app.data.Movement
import com.aprovecha.app.data.ProductRow
import com.aprovecha.app.domain.*
import java.util.UUID

enum class StockFocus(val label: String) {
    ALL("Todos los lotes"), SOON("Usar pronto"), REVIEW("Por revisar")
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(state: InventoryState, alias: (String?) -> List<String>,
                    focus: StockFocus = StockFocus.ALL, groceries: List<Grocery> = emptyList(), details: (Long) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var place by rememberSaveable { mutableStateOf<Place?>(null) }
    var filter by rememberSaveable(focus) { mutableStateOf(focus) }
    val active = state.lots.filter(Lot::active)
    var shelves by rememberSaveable(focus) { mutableStateOf(focus == StockFocus.ALL) }
    val cabinet = place ?: Place.FRIDGE
    val visiblePlace = if (shelves) cabinet else place
    val groups = active.filter { lot ->
        (visiblePlace == null || lot.place == visiblePlace) &&
            when (filter) {
                StockFocus.ALL -> true
                StockFocus.SOON -> lot.priority(state.today)
                StockFocus.REVIEW -> lot.date != null && lot.date < state.today
            } &&
            (listOf(lot.name, lot.code.orEmpty()) + alias(lot.ingredientId)).any { normalize(query) in normalize(it) }
    }.groupBy { it.groupKey() }.values.sortedBy { normalize(it.first().name) }

    Page {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Title("Mi cocina")
                Text("${active.size} ${if (active.size == 1) "lote activo" else "lotes activos"}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = {
                    shelves = !shelves
                    if (shelves) filter = StockFocus.ALL
                },
                modifier = Modifier.heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) {
                AppIcon(if (shelves) R.drawable.ic_list else R.drawable.ic_grid_2x2, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (shelves) "Lista" else "Estantes")
            }
        }
        FoodField("Buscar alimento", query, leading = R.drawable.ic_search) { query = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val places = if (shelves) Place.entries else listOf(null) + Place.entries
            places.forEach { option ->
                FilterChip(
                    selected = visiblePlace == option,
                    onClick = { place = option },
                    label = { Text(option?.label ?: "Todo") },
                    leadingIcon = option?.let { place -> { AppIcon(place.icon(), modifier = Modifier.size(16.dp)) } },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
        if (shelves) {
            InventoryShelves(cabinet, groups, groceries, state.today, query.isNotBlank() || filter != StockFocus.ALL, details)
            if (active.isEmpty()) Text("Añade lo que tienes en casa para organizarlo y encontrar ideas de recetas.")
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StockFocus.entries.forEach { option ->
                    FilterChip(filter == option, { filter = option }, label = { Text(option.label) },
                        modifier = Modifier.heightIn(min = 48.dp))
                }
            }
            StockList(groups, active.isEmpty(), groceries, state.today, details)
        }
    }
}

@Composable
private fun StockList(groups: List<List<Lot>>, empty: Boolean, groceries: List<Grocery>,
                      today: java.time.LocalDate, details: (Long) -> Unit) {
    if (groups.isEmpty()) {
        if (empty) IllustratedEmpty(R.drawable.art_cocina, "Tu cocina está vacía.",
            "Los alimentos que añadas aquí aparecerán en las sugerencias de recetas.")
        else Text("No encontramos alimentos con esos filtros.")
    }
    groups.forEach { group ->
        val first = group.first()
        val nearest = group.minWith(lotOrder)
        val summary = group.stockAmount()
        val grocery = first.grocery(groceries)
        OutlinedCard(onClick = { details(first.id) }, modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                ProductPhoto(first.photo ?: grocery?.photo, grocery?.group, Modifier.size(54.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(first.name, style = MaterialTheme.typography.titleMedium)
                    Text(if (group.size == 1) "$summary · ${first.place.label}" else "$summary · ${group.size} lotes")
                    LotStatus(nearest, today)
                }
                AppIcon(R.drawable.ic_arrow_right, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun LotScreen(state: InventoryState, id: Long, vm: KitchenViewModel, edit: (Lot) -> Unit, recipes: (String) -> Unit) {
    val parent = state.lots.firstOrNull { it.id == id }
    var moveLotId by rememberSaveable(id) { mutableStateOf<Long?>(null) }
    var moveType by rememberSaveable(id) { mutableStateOf<Movement?>(null) }
    var quantity by rememberSaveable(id) { mutableStateOf("") }
    var movementId by rememberSaveable(id) { mutableStateOf("") }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val failure by vm.message.collectAsStateWithLifecycle()
    var relocationId by rememberSaveable(id) { mutableStateOf<Long?>(null) }
    val relocating = state.lots.firstOrNull { it.id == relocationId }
    val target = state.lots.firstOrNull { it.id == moveLotId }
    val movement = moveType
    fun show(lot: Lot, kind: Movement) {
        vm.dismissMessage()
        moveLotId = lot.id
        moveType = kind
        quantity = ""
        movementId = UUID.randomUUID().toString()
    }
    if (target != null && movement != null) {
        val amount = parseQuantity(quantity)
        val valid = movement != Movement.USED || (amount != null && amount.signum() > 0 &&
            target.quantity != null && amount <= target.quantity)
        val action = when (movement) {
            Movement.USED -> "Descontar"
            Movement.FINISHED -> "Marcar como terminado"
            Movement.DISCARDED -> "Registrar descarte"
            Movement.COOKED -> error("Un movimiento de receta se confirma por separado")
        }
        AlertDialog(
            onDismissRequest = { if (!busy) moveType = null },
            title = { Text(action) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${target.name} · ${target.amountText()}")
                    if (movement == Movement.USED) {
                        OutlinedTextField(quantity, { quantity = it }, label = { Text("Cantidad en ${target.unit.label}") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            isError = quantity.isNotEmpty() && !valid,
                            supportingText = if (quantity.isNotEmpty() && !valid) {
                                { Text("La cantidad debe ser mayor que cero y caber en el lote.") }
                            } else null)
                    }
                    failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton({ vm.movement(target, movementId, movement, quantity) { moveType = null } },
                    enabled = valid && !busy) { Text(action) }
            },
            dismissButton = { TextButton({ moveType = null }, enabled = !busy) { Text("Cancelar") } },
        )
    }
    if (relocating != null) {
        RelocateLotDialog(relocating, busy, failure, close = { relocationId = null }) { destination ->
            vm.relocate(relocating, destination) { relocationId = null }
        }
    }

    Page {
        if (parent == null) {
            Text("Ese alimento ya no está en esta cocina.")
            return@Page
        }
        Title(parent.name)
        val grocery = parent.grocery(vm.groceries)
        (parent.photo ?: grocery?.photo)?.let {
            ProductPhoto(it, grocery?.group, Modifier.width(154.dp).height(112.dp))
        }
        parent.packageSize?.let { Text("Envase de ${it.label()}") }
        parent.ingredientId?.let { Secondary("Ver recetas con este ingrediente") { recipes(it) } }
        state.lots.filter { it.groupKey() == parent.groupKey() }.sortedWith(lotOrder).forEach { lot ->
            HorizontalDivider()
            Section("${lot.place.label} · ${lot.amountText()}")
            LotStatus(lot, state.today)
            lot.date?.let { Text("Fecha de etiqueta: ${it.display()} · ${lot.label.label}") }
            if (lot.active) {
                Secondary("Editar lote", enabled = !busy) { edit(lot) }
                Secondary("Mover lote", enabled = !busy) {
                    vm.dismissMessage()
                    relocationId = lot.id
                }
                Secondary(if (lot.soon) "Quitar marca Usar pronto" else "Marcar Usar pronto", enabled = !busy) { vm.toggle(lot) }
                if (lot.quantity != null) Secondary("Descontar una parte", enabled = !busy) { show(lot, Movement.USED) }
                Secondary("Marcar terminado", enabled = !busy) { show(lot, Movement.FINISHED) }
                Secondary("Registrar descarte", enabled = !busy) { show(lot, Movement.DISCARDED) }
            }
        }
    }
}

@Composable
private fun RelocateLotDialog(lot: Lot, busy: Boolean, failure: String?, close: () -> Unit, move: (Place) -> Unit) {
    var destination by rememberSaveable(lot.id) { mutableStateOf<Place?>(null) }
    val otherPlaces = Place.entries.filterNot { it == lot.place }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text("Mover lote") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${lot.name} · ${lot.amountText()} · ${lot.place.label}")
                lot.date?.let { Text(it.display(), style = MaterialTheme.typography.bodySmall) }
                Column(Modifier.selectableGroup()) {
                    otherPlaces.forEach { place ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = destination == place, enabled = !busy, role = Role.RadioButton,
                                onClick = { destination = place },
                            ),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            RadioButton(destination == place, onClick = null, enabled = !busy)
                            AppIcon(place.icon(), Modifier.size(18.dp))
                            Text(place.label)
                        }
                    }
                }
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({ destination?.let(move) }, enabled = !busy && destination in otherPlaces) {
                Text("Confirmar traslado")
            }
        },
        dismissButton = { TextButton(close, enabled = !busy) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoodScreen(
    draft: FoodDraft,
    vm: KitchenViewModel,
    busy: Boolean,
    recent: List<ProductRow>,
    ingredients: List<Pair<String, String>>,
    back: () -> Unit,
    save: () -> Unit,
    saveAndAdd: () -> Unit,
    scanCode: (() -> Unit)? = null,
    scanDate: (() -> Unit)? = null,
    chooseProduct: (() -> Unit)? = null,
    codeSummary: @Composable () -> Unit = {},
) {
    var checked by rememberSaveable(draft.token) { mutableStateOf(false) }
    var cancel by rememberSaveable(draft.token) { mutableStateOf(false) }
    val errors = if (checked) draft.problems() else emptyMap()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photoError by rememberSaveable(draft.token) { mutableStateOf(false) }
    var photoLoading by remember { mutableStateOf(false) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            photoLoading = true
            val photo = storeProductPhoto(context, uri)
            photoError = photo == null
            photo?.let { vm.applyPhoto(draft.token, it) }
            photoLoading = false
        }
    }
    val requestBack = {
        if (!busy) {
            if (vm.dirty()) cancel = true else {
                vm.clearDraft()
                back()
            }
        }
    }

    BackHandler { requestBack() }
    if (cancel) {
        AlertDialog(
            onDismissRequest = { cancel = false },
            title = { Text("¿Qué hacemos con el borrador?") },
            text = { Text("Puedes continuar la edición o volver a la cocina.") },
            confirmButton = {
                TextButton({
                    vm.keepDraft()
                    cancel = false
                    back()
                }) { Text("Conservar borrador") }
            },
            dismissButton = {
                TextButton({ vm.clearDraft(); cancel = false; back() }) { Text("Descartar borrador") }
            },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            Page {
                Title(when {
                    draft.shoppingId != null -> "Guardar en mi cocina"
                    draft.lotId != null -> "Editar lote"
                    else -> "Añadir alimento"
                })
                if (chooseProduct != null) {
                    FilledTonalButton(chooseProduct, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        AppIcon(R.drawable.ic_shopping_basket)
                        Spacer(Modifier.width(9.dp))
                        Text("Elegir producto del catálogo")
                    }
                }
                if (scanCode != null && scanDate != null) {
                    ScanActions(busy, scanCode, scanDate)
                }
                codeSummary()
                if (draft.lotId == null && recent.isNotEmpty()) {
                    Choice("Repetir producto reciente", null, listOf<ProductRow?>(null) + recent,
                        { it?.name ?: "Elegir reciente" }) { it?.let(vm::repeatProduct) }
                }
                FoodField("Nombre", draft.name, errors["name"]) { value -> vm.edit { it.copy(name = value.take(120)) } }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    if (draft.photo != null) ProductPhoto(draft.photo, null, Modifier.size(54.dp))
                    TextButton({
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, enabled = !busy && !photoLoading, modifier = Modifier.heightIn(min = 48.dp)) {
                        AppIcon(R.drawable.ic_image, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (photoLoading) "Preparando foto…" else if (draft.photo == null) "Añadir foto" else "Cambiar foto")
                    }
                }
                if (photoError) Text("No se pudo abrir esa foto.", color = MaterialTheme.colorScheme.error)
                Choice("Ingrediente del recetario", draft.ingredientId, listOf(null) + ingredients.map { it.first },
                    { id -> ingredients.firstOrNull { it.first == id }?.second ?: "Sin vincular" }) { id ->
                    vm.edit { it.copy(ingredientId = id) }
                }
                FoodField("Cantidad (opcional)", draft.quantity, errors["quantity"], KeyboardType.Decimal) { value ->
                    vm.edit { it.copy(quantity = value.take(24)) }
                }
                val sizes = draft.quantityOptions.ifEmpty {
                    when (draft.unit) {
                        Measure.G, Measure.ML -> listOf("100", "250", "500", "1000")
                        Measure.KG, Measure.L -> listOf("0.25", "0.5", "1", "2")
                        Measure.UNIT -> listOf("1", "2", "6", "12")
                    }
                }
                draft.packageSize?.let { size ->
                    TextButton({
                        vm.edit { it.copy(quantity = size.amount, unit = size.unit, quantityOptions = emptyList()) }
                    }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Usar envase de ${size.label()}") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sizes.forEach { amount ->
                        FilterChip(parseQuantity(draft.quantity)?.compareTo(amount.toBigDecimal()) == 0,
                            { vm.edit { it.copy(quantity = amount) } },
                            label = { Text(PackageSize(amount, draft.unit).label()) },
                            modifier = Modifier.heightIn(min = 48.dp))
                    }
                }
                Choice("Unidad", draft.unit, Measure.entries, { it.label }) { unit ->
                    vm.edit { it.copy(unit = unit, quantityOptions = emptyList()) }
                }
                Choice("Ubicación", draft.place, Place.entries, { it.label }) { place -> vm.edit { it.copy(place = place) } }
                FoodField("Fecha de etiqueta (DD/MM/AAAA)", draft.date, errors["date"], KeyboardType.Ascii) { value ->
                    vm.edit { it.copy(date = value.take(10)) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabelCalendarButton(readManualDate(draft.date), enabled = !busy) { date ->
                        vm.edit { it.copy(date = date.formText()) }
                    }
                    if (draft.date.isNotBlank()) {
                        TextButton({
                            vm.edit { it.copy(date = "", label = LabelType.UNKNOWN) }
                        }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Quitar fecha") }
                    }
                }
                Choice("Tipo de etiqueta", draft.label, LabelType.entries, { it.label }) { label -> vm.edit { it.copy(label = label) } }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(draft.soon, role = Role.Checkbox) { soon ->
                    vm.edit { it.copy(soon = soon) }
                }, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(draft.soon, onCheckedChange = null, modifier = Modifier.padding(horizontal = 12.dp))
                    Text("Usar pronto")
                }
                TextButton(requestBack, enabled = !busy) { Text("Cancelar") }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                contentAlignment = androidx.compose.ui.Alignment.Center) {
                Column(Modifier.widthIn(max = 644.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                    Primary(if (busy) "Guardando…" else "Guardar alimento", !busy && !photoLoading) {
                        checked = true
                        if (draft.problems().isEmpty()) save()
                    }
                    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                    if (draft.lotId == null && draft.shoppingId == null && draft.name.isNotBlank() && !keyboardOpen) {
                        TextButton(
                            onClick = {
                                checked = true
                                if (draft.problems().isEmpty()) saveAndAdd()
                            },
                            enabled = !busy && !photoLoading,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            AppIcon(R.drawable.ic_plus, Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Text("Guardar y añadir otro")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FoodField(
    label: String,
    value: String,
    error: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    @DrawableRes leading: Int? = null,
    change: (String) -> Unit,
) {
    OutlinedTextField(
        value, change, Modifier.fillMaxWidth(),
        label = { Text(label) }, isError = error != null,
        leadingIcon = leading?.let { { AppIcon(it) } },
        supportingText = error?.let { { Text(it) } }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}

internal fun Place.icon() = when (this) {
    Place.FRIDGE -> R.drawable.ic_refrigerator
    Place.PANTRY -> R.drawable.ic_archive
    Place.FREEZER -> R.drawable.ic_snowflake
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanActions(busy: Boolean, scanCode: () -> Unit, scanDate: () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(Triple("Escanear código", R.drawable.ic_scan_barcode, scanCode),
            Triple("Escanear fecha", R.drawable.ic_scan_text, scanDate)).forEach { (text, icon, action) ->
            FilledTonalButton(action, enabled = !busy, modifier = Modifier.heightIn(min = 52.dp)) {
                AppIcon(icon, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(text)
            }
        }
    }
}
