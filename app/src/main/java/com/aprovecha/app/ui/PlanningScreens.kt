package com.aprovecha.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aprovecha.app.R
import com.aprovecha.app.data.ActivityEntry
import com.aprovecha.app.data.Movement
import com.aprovecha.app.data.ShoppingRow
import com.aprovecha.app.domain.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Spanish = Locale.forLanguageTag("es-EC")
private val shortDay = DateTimeFormatter.ofPattern("EEE", Spanish)
private val fullDay = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Spanish)

@Composable
fun PlanScreen(
    state: InventoryState,
    book: RecipeBook,
    openMeal: (PlannedMeal) -> Unit,
    chooseRecipe: (MealKey) -> Unit,
    editMeal: (PlannedMeal) -> Unit,
    removeMeal: (MealKey) -> Unit,
    toShopping: (ShoppingNeeds) -> Unit,
) {
    var selectedDate by rememberSaveable(state.kitchen) { mutableStateOf(state.today.toString()) }
    val selected = LocalDate.parse(selectedDate).coerceIn(state.today, state.today.plusDays(6))
    var remove by remember { mutableStateOf<PlannedMeal?>(null) }
    val meals = state.extras.meals
    val needs = remember(book, meals, state.lots, state.today) { weeklyNeeds(meals, book, state.lots, state.today) }
    val dates = (0L..6L).map(state.today::plusDays)
    Page {
        Title("Plan semanal")
        Text("Organiza tus comidas y calcula la compra con el stock de tu cocina.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(dates, key = { it.toString() }) { date ->
                val label = if (date == state.today) "Hoy" else date.format(shortDay).replaceFirstChar { it.titlecase(Spanish) }
                FilterChip(selected == date, { selectedDate = date.toString() },
                    label = { Text("$label ${date.dayOfMonth}") }, modifier = Modifier.heightIn(min = 48.dp))
            }
        }
        Section(selected.format(fullDay).replaceFirstChar { it.titlecase(Spanish) })
        MealSlot.entries.forEach { slot ->
            val meal = meals.firstOrNull { it.key == MealKey(selected, slot) }
            val recipe = book.recipes.firstOrNull { it.id == meal?.recipeId }
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(slot.label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    if (meal == null || recipe == null) {
                        TextButton({ chooseRecipe(MealKey(selected, slot)) }, Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(start = 0.dp, end = 12.dp)) {
                            AppIcon(R.drawable.ic_plus)
                            Spacer(Modifier.width(6.dp))
                            Text("Añadir ${slot.label.lowercase(Spanish)}")
                        }
                    } else {
                        Text(recipe.name, style = MaterialTheme.typography.titleLarge)
                        Text("${servingsLabel(meal.servings)} · ${recipe.minutes} min")
                        if (meal.cooked) Status("Preparado")
                        FlowActions(
                            "Ver receta" to { openMeal(meal) },
                            *(if (meal.cooked) emptyArray() else arrayOf("Editar" to { editMeal(meal) }, "Quitar" to { remove = meal })),
                        )
                    }
                }
            }
        }
        remember(meals, book, state.today) { menuText(meals, book, state.today) }?.let { ShareMenu(it) }
        Section("Compra de los próximos 7 días")
        when {
            meals.none { it.key.date in dates && !it.cooked } -> Text("Añade una comida para calcular qué necesitas comprar.")
            needs.missing.isEmpty() && needs.toCheck.isEmpty() -> Text("El stock previsto cubre las comidas pendientes.")
            else -> {
                needs.missing.forEach { gap -> Text("${book.name(gap.ingredient)} · ${gap.amount.display()} ${gap.unit.label}") }
                if (needs.toCheck.isNotEmpty()) Text("Por comprobar: ${needs.toCheck.joinToString(", ", transform = book::name)}.",
                    color = MaterialTheme.colorScheme.tertiary)
                if (needs.missing.isNotEmpty()) Primary("Añadir faltantes a compra") { toShopping(needs) }
            }
        }
    }
    remove?.let { meal ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text("Quitar del plan") },
            text = { Text("Se quitará la comida de ${meal.key.slot.label.lowercase(Spanish)}.") },
            confirmButton = { TextButton({ removeMeal(meal.key); remove = null }) { Text("Quitar comida") } },
            dismissButton = { TextButton({ remove = null }) { Text("Cancelar") } })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlowActions(vararg actions: Pair<String, () -> Unit>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { (label, action) ->
            TextButton(action, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
        }
    }
}

fun servingsLabel(servings: Int) = "$servings ${if (servings == 1) "ración" else "raciones"}"

@Composable
fun ServingPicker(servings: Int, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedIconButton({ change(servings - 1) }, enabled = servings > 1, modifier = Modifier.size(48.dp)) {
            AppIcon(R.drawable.ic_minus, description = "Quitar una ración")
        }
        Text(servingsLabel(servings), style = MaterialTheme.typography.titleMedium)
        OutlinedIconButton({ change(servings + 1) }, enabled = servings < 8, modifier = Modifier.size(48.dp)) {
            AppIcon(R.drawable.ic_plus, description = "Añadir una ración")
        }
    }
}

@Composable
fun PlanRecipePicker(book: RecipeBook, choose: (Recipe) -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    Page {
        Title("Elegir receta")
        FoodField("Buscar receta", search, leading = R.drawable.ic_search) { search = it }
        val found = book.recipes.filter { normalize(search) in normalize(it.name) }
        if (found.isEmpty()) Text("No encontramos recetas con ese nombre.")
        found.forEach { recipe ->
            Surface(onClick = { choose(recipe) }, shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RecipePhoto(recipe, Modifier.size(60.dp).clip(MaterialTheme.shapes.small), thumbnail = true)
                    Column(Modifier.weight(1f)) {
                        Text(recipe.name, style = MaterialTheme.typography.titleMedium)
                        Text("${recipe.minutes} min", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AppIcon(R.drawable.ic_arrow_right, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun ScheduleMeal(
    recipe: Recipe,
    initial: MealKey?,
    state: InventoryState,
    fixedKey: Boolean,
    save: (PlannedMeal) -> Unit,
) {
    val existing = state.extras.meals.firstOrNull { it.key == initial && it.recipeId == recipe.id && !it.cooked }
    var day by rememberSaveable(recipe.id, initial) { mutableStateOf((initial?.date ?: state.today).toString()) }
    var slot by rememberSaveable(recipe.id, initial) { mutableStateOf(initial?.slot ?: MealSlot.LUNCH) }
    var servings by rememberSaveable(recipe.id, initial) { mutableIntStateOf(if (fixedKey) existing?.servings ?: recipe.servings else recipe.servings) }
    var replace by rememberSaveable { mutableStateOf(false) }
    val key = MealKey(LocalDate.parse(day), slot)
    val occupant = state.extras.meals.firstOrNull { it.key == key && (it.recipeId != recipe.id || it.cooked) }
    val selection = PlannedMeal(key, recipe.id, servings)
    Page {
        Title("Programar comida")
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppIcon(R.drawable.ic_calendar_days)
                Section(recipe.name)
                Text("${recipe.minutes} min")
            }
        }
        if (fixedKey) {
            Text("${key.date.format(fullDay).replaceFirstChar { it.titlecase(Spanish) }} · ${key.slot.label}")
        } else {
            Choice("Día", day, (0L..6L).map { state.today.plusDays(it).toString() },
                { LocalDate.parse(it).format(fullDay).replaceFirstChar { c -> c.titlecase(Spanish) } }) { day = it }
            Choice("Comida", slot, MealSlot.entries, { it.label }) { slot = it }
        }
        Section("Raciones")
        ServingPicker(servings) { servings = it }
        if (occupant != null) Status("Ya hay una comida en este horario", attention = true)
        Primary("Guardar en el plan") {
            if (occupant == null) save(selection) else replace = true
        }
    }
    if (replace) {
        AlertDialog(onDismissRequest = { replace = false }, title = { Text("¿Cambiar esta comida?") },
            text = { Text("La receta ocupará el horario seleccionado.") },
            confirmButton = { TextButton({ replace = false; save(selection) }) { Text("Cambiar comida") } },
            dismissButton = { TextButton({ replace = false }) { Text("Cancelar") } })
    }
}

@Composable
fun ShoppingScreen(
    state: InventoryState,
    busy: Boolean,
    save: (String, String, Measure, ShoppingRow?, () -> Unit) -> Unit,
    check: (ShoppingRow, Boolean) -> Unit,
    delete: (ShoppingRow) -> Unit,
    stock: (ShoppingRow) -> Unit,
    openPlan: () -> Unit,
) {
    val context = LocalContext.current
    val list = state.extras.shopping
    val remaining = list.filterNot(ShoppingRow::checked)
    val bought = list.filter(ShoppingRow::checked)
    var editId by rememberSaveable(state.kitchen) { mutableStateOf<String?>(null) }
    var discard by remember { mutableStateOf<ShoppingRow?>(null) }
    Page {
        Title("Lista de compra")
        if (list.isNotEmpty()) {
            Text("${remaining.size} por comprar · ${bought.size} en la cesta",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            LinearProgressIndicator(
                progress = { bought.size.toFloat() / list.size },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            IllustratedEmpty(R.drawable.art_compra, "Tu lista está vacía",
                "Añade lo que necesitas o trae los faltantes del plan semanal.")
        }
        Primary("Añadir a la compra", !busy) { editId = "" }
        if (list.isEmpty()) Secondary("Ver plan semanal", onClick = openPlan)
        if (remaining.isNotEmpty()) {
            Section("Por comprar")
            remaining.forEach { item -> ShoppingItem(item, busy, { check(item, it) }, { editId = item.id }) }
            TextButton({
                val body = remaining.joinToString("\n", prefix = "Lista de compra\n\n") { item ->
                    "• ${item.name}" + (item.amount?.let { " · ${it.display()} ${item.unit.label}" } ?: "")
                }
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, body)
                }, "Compartir lista de compra"))
            }, Modifier.heightIn(min = 48.dp)) {
                AppIcon(R.drawable.ic_share_2)
                Spacer(Modifier.width(8.dp))
                Text("Compartir pendientes")
            }
        }
        if (bought.isNotEmpty()) {
            Section("En la cesta")
            bought.forEach { item ->
                ShoppingItem(item, busy, { check(item, it) }, { editId = item.id }) {
                    FlowActions("Guardar en mi cocina" to { stock(item) }, "Quitar" to { discard = item })
                }
            }
        }
    }
    editId?.let { id ->
        val item = list.firstOrNull { it.id == id }
        if (id.isBlank() || item != null) ShoppingEditor(
            item, busy, close = { editId = null }, remove = item?.let { row -> { editId = null; discard = row } },
            persist = { name, amount, unit -> save(name, amount, unit, item) { editId = null } },
        )
    }
    discard?.let { item ->
        AlertDialog(onDismissRequest = { discard = null }, title = { Text("Quitar de la lista") }, text = { Text(item.name) },
            confirmButton = { TextButton({ delete(item); discard = null }) { Text("Quitar") } },
            dismissButton = { TextButton({ discard = null }) { Text("Cancelar") } })
    }
}

@Composable
private fun ShoppingItem(
    item: ShoppingRow,
    busy: Boolean,
    toggle: (Boolean) -> Unit,
    edit: () -> Unit,
    actions: @Composable () -> Unit = {},
) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 60.dp)
                    .toggleable(item.checked, enabled = !busy, role = Role.Checkbox, onValueChange = toggle),
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(item.checked, null, modifier = Modifier.padding(horizontal = 14.dp))
                    Column(Modifier.padding(vertical = 10.dp)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium)
                        item.amount?.let { Text("${it.display()} ${item.unit.label}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                IconButton(edit, enabled = !busy) { AppIcon(R.drawable.ic_pencil, description = "Editar ${item.name}") }
            }
            actions()
        }
    }
}

@Composable
private fun ShoppingEditor(
    item: ShoppingRow?,
    busy: Boolean,
    close: () -> Unit,
    remove: (() -> Unit)?,
    persist: (String, String, Measure) -> Unit,
) {
    var name by rememberSaveable(item?.id) { mutableStateOf(item?.name.orEmpty()) }
    var amount by rememberSaveable(item?.id) { mutableStateOf(item?.amount?.display().orEmpty()) }
    var unit by rememberSaveable(item?.id) { mutableStateOf(item?.unit ?: Measure.UNIT) }
    val amountInvalid = amount.isNotBlank() && (parseQuantity(amount)?.signum() ?: 0) <= 0
    AlertDialog(onDismissRequest = { if (!busy) close() },
        title = { Text(if (item == null) "Añadir a la compra" else "Editar producto") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FoodField("Producto", name) { name = it.take(120) }
                FoodField("Cantidad (opcional)", amount, if (amountInvalid) "Indica una cantidad mayor que cero." else null,
                    KeyboardType.Decimal) { amount = it.take(24) }
                Choice("Unidad", unit, Measure.entries, { it.label }) { unit = it }
                if (remove != null) TextButton(remove, enabled = !busy) { Text("Quitar de la lista") }
            }
        },
        confirmButton = { TextButton({ persist(name, amount, unit) }, enabled = name.isNotBlank() && !amountInvalid && !busy) { Text("Guardar producto") } },
        dismissButton = { TextButton(close, enabled = !busy) { Text("Cancelar") } })
}

@Composable
fun HistoryScreen(entries: List<ActivityEntry>, book: RecipeBook, recipe: (String) -> Unit) {
    val zone = ZoneId.systemDefault()
    Page {
        Title("Actividad de cocina")
        if (entries.isEmpty()) Text("Aquí aparecen las preparaciones, los consumos y los descartes que registres.")
        entries.groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }.forEach { (day, items) ->
            Section(day.format(fullDay).replaceFirstChar { it.titlecase(Spanish) })
            items.forEach { entry ->
                val name = book.recipes.firstOrNull { it.id == entry.recipeId }?.name ?: entry.foodName ?: "Alimento"
                val kind = when (entry.kind) {
                    Movement.COOKED -> "Preparado"
                    Movement.USED -> "Consumo registrado"
                    Movement.FINISHED -> "Terminado"
                    Movement.DISCARDED -> "Descarte registrado"
                }
                ListItem(
                    headlineContent = { Text(name) },
                    supportingContent = { Text("$kind · ${entry.lotCount} ${if (entry.lotCount == 1) "lote" else "lotes"}") },
                    leadingContent = { AppIcon(R.drawable.ic_check) },
                    trailingContent = entry.recipeId?.let { id -> { TextButton({ recipe(id) }) { Text("Ver receta") } } },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                )
            }
        }
    }
}
