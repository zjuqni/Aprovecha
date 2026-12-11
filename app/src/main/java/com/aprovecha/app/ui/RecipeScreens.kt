package com.aprovecha.app.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aprovecha.app.R
import com.aprovecha.app.data.Deduction
import com.aprovecha.app.domain.*
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.UUID

private val Spanish = Locale.forLanguageTag("es-EC")

internal fun RecipeMatch.reason(book: RecipeBook): String = when (coverage) {
    Coverage.COMPLETE -> if (priorityLots.isEmpty()) "Tienes todos los ingredientes." else {
        "Usa primero " + priorityLots.joinToString(", ") { it.name.lowercase(Spanish) } + "."
    }
    Coverage.CLOSE -> ingredients.first { it.missing.signum() > 0 }.let {
        "Te faltan ${it.missing.display()} ${it.requirement.unit.label} de ${book.name(it.requirement.ingredient).lowercase(Spanish)}."
    }
    Coverage.CHECK -> ingredients.filter { it.needsCheck }.joinToString(", ", prefix = "Comprueba el stock de ", postfix = ".") {
        book.name(it.requirement.ingredient).lowercase(Spanish)
    }
    Coverage.MISSING -> ingredients.filter { !it.needsCheck && it.missing.signum() > 0 }
        .joinToString(", ", prefix = "Te faltan ", postfix = ".") {
            book.name(it.requirement.ingredient).lowercase(Spanish)
        }
}

private enum class RecipeFilter(val label: String) {
    ALL("Todas"), QUICK("Hasta 15 min"), SAVED("Favoritas")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeCatalog(
    matches: List<RecipeMatch>,
    book: RecipeBook,
    initialIngredient: String?,
    favorites: Set<String>,
    details: (String) -> Unit,
) {
    var ingredient by rememberSaveable(initialIngredient) { mutableStateOf(initialIngredient) }
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(RecipeFilter.ALL) }
    var category by rememberSaveable { mutableStateOf<RecipeCategory?>(null) }
    var country by rememberSaveable { mutableStateOf<RecipeCountry?>(null) }
    var choosingCountry by rememberSaveable { mutableStateOf(false) }
    var coverage by rememberSaveable { mutableStateOf<Coverage?>(null) }
    var filtersOpen by rememberSaveable { mutableStateOf(initialIngredient != null) }
    val activeFilters = listOf(ingredient, category, coverage).count { it != null }
    val query = normalize(search)
    val regional = remember(book) { book.recipes.mapNotNull(Recipe::country).groupingBy { it }.eachCount() }
    val largeText = LocalDensity.current.fontScale >= 1.35f
    val shown = matches.filter { match ->
        val recipe = match.recipe
        (country == null || recipe.country == country) &&
            (category == null || recipe.category == category) &&
            (coverage == null || match.coverage == coverage) &&
            (ingredient == null || match.ingredients.any { it.requirement.ingredient == ingredient }) &&
            (query in normalize(recipe.name) || recipe.country?.label?.let { query in normalize(it) } == true ||
                recipe.requirements.any { req ->
                book.aliases(req.ingredient).any { query in normalize(it) }
            }) &&
            when (filter) {
                RecipeFilter.ALL -> true
                RecipeFilter.QUICK -> recipe.minutes <= 15
                RecipeFilter.SAVED -> recipe.id in favorites
            }
    }
    val sections = listOf(
        Coverage.COMPLETE to "Puedes cocinarlo", Coverage.CLOSE to "Te falta poco",
        Coverage.CHECK to "Por comprobar", Coverage.MISSING to "Más recetas",
    )
    if (choosingCountry) {
        RecipeCountryDialog(regional, country, close = { choosingCountry = false }) {
            country = it
            choosingCountry = false
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyVerticalGrid(
            columns = if (largeText) GridCells.Fixed(1) else GridCells.Adaptive(158.dp),
            modifier = Modifier.widthIn(max = 740.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Title("Recetas") }
                    OutlinedButton({ choosingCountry = true }, Modifier.heightIn(min = 48.dp).widthIn(max = 180.dp),
                        shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                        Text(country?.label ?: "Por país", Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(4.dp))
                        AppIcon(R.drawable.ic_chevron_down, Modifier.size(16.dp))
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                FoodField("Buscar receta", search, leading = R.drawable.ic_search) { search = it }
            }
            if (country == null && activeFilters == 0 && search.isBlank() && filter == RecipeFilter.ALL) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    RegionalRecipePreview(book, details)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecipeFilter.entries.forEach { option ->
                        FilterChip(filter == option, { filter = option }, { Text(option.label) },
                            modifier = Modifier.heightIn(min = 48.dp))
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${shown.size} ${if (shown.size == 1) "receta" else "recetas"}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    TextButton({ filtersOpen = !filtersOpen }, Modifier.heightIn(min = 48.dp)) {
                        AppIcon(R.drawable.ic_list_filter, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (filtersOpen) "Ocultar filtros" else if (activeFilters == 0) "Filtros" else "Filtros ($activeFilters)")
                    }
                }
            }
            if (filtersOpen) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Choice("Disponibilidad", coverage, listOf(null) + Coverage.entries,
                        { key -> sections.firstOrNull { it.first == key }?.second ?: "Cualquier disponibilidad" }) { coverage = it }
                    Choice("Ingrediente", ingredient, listOf(null) + book.ingredients.sortedBy { normalize(it.name) }.map { it.id },
                        { id -> id?.let(book::name) ?: "Todos los ingredientes" }) { ingredient = it }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RecipeCategory.entries.forEach { kind ->
                            FilterChip(category == kind, { category = if (category == kind) null else kind }, { Text(kind.label) },
                                modifier = Modifier.heightIn(min = 48.dp),
                                leadingIcon = { AppIcon(kind.icon(), modifier = Modifier.size(18.dp)) })
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(if (filter == RecipeFilter.SAVED && favorites.isEmpty()) "Guarda una receta como favorita para encontrarla aquí."
                        else "No encontramos recetas con esos filtros.")
                }
            }
            sections.forEach { (group, label) ->
                val recipes = shown.filter { it.coverage == group }
                if (recipes.isNotEmpty()) {
                    if (coverage == null && shown.size > 1) {
                        item(span = { GridItemSpan(maxLineSpan) }) { Section(label) }
                    }
                    items(recipes, key = { it.recipe.id },
                        span = { GridItemSpan(if (shown.size == 1) maxLineSpan else 1) }) { match ->
                        val recipe = match.recipe
                        RecipeGalleryCard(match, book, recipe.id in favorites) { details(recipe.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeGalleryCard(match: RecipeMatch, book: RecipeBook, favorite: Boolean, open: () -> Unit) {
    val recipe = match.recipe
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium, color = colors.surface) {
        Column {
            RecipePhoto(recipe, Modifier.fillMaxWidth().aspectRatio(1.55f))
            Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(listOfNotNull(recipe.country?.label, "${recipe.minutes} min").joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = colors.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(recipe.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (favorite) AppIcon(R.drawable.ic_heart, Modifier.size(18.dp), description = "Favorita")
                }
                if (match.coverage != Coverage.MISSING) {
                    Text(match.reason(book), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun RecipeDetails(
    item: RecipeMatch,
    book: RecipeBook,
    favorite: Boolean,
    changeFavorite: () -> Unit,
    servingsChanged: ((Int) -> Unit)?,
    schedule: () -> Unit,
    buy: (ShoppingNeeds) -> Unit,
    cook: () -> Unit,
) {
    val recipe = item.recipe
    val needs = item.shoppingNeeds()
    Page {
        Title(recipe.name)
        RecipePhoto(recipe, Modifier.fillMaxWidth().height(220.dp).clip(MaterialTheme.shapes.large))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppIcon(recipe.category.icon(), modifier = Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
            Text(listOfNotNull(recipe.country?.label, recipe.category.label, "${recipe.minutes} min").joinToString(" · "),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge)
        }
        if (recipe.summary.isNotBlank()) Text(recipe.summary, style = MaterialTheme.typography.bodyLarge)
        FlowRowActionsForRecipe(favorite, changeFavorite, schedule)
        if (servingsChanged != null) ServingPicker(recipe.servings, servingsChanged)
        else Text(servingsLabel(recipe.servings), style = MaterialTheme.typography.titleMedium)
        Text(item.reason(book))
        Primary("Empezar a cocinar", onClick = cook)
        if (needs.missing.isNotEmpty()) Secondary("Añadir faltantes a compra") { buy(needs) }
        Section("Ingredientes")
        item.ingredients.forEach { stock ->
            val req = stock.requirement
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${req.amount.display()} ${req.unit.label} · ${book.name(req.ingredient)}",
                    style = MaterialTheme.typography.titleMedium)
                if (stock.needsCheck) Text("Comprueba la cantidad o la unidad.", color = MaterialTheme.colorScheme.tertiary)
                else if (stock.missing.signum() > 0) Text("Faltan ${stock.missing.display()} ${req.unit.label}",
                    color = MaterialTheme.colorScheme.tertiary)
                else Text("Hay ${stock.verified.display()} ${req.unit.label} en tu cocina.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
        }
        Section("Preparación")
        recipe.steps.forEachIndexed { index, step -> Text("${index + 1}. $step") }
        if (recipe.tip.isNotBlank()) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppIcon(R.drawable.ic_info)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Consejo de cocina", style = MaterialTheme.typography.titleMedium)
                        Text(recipe.tip)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowActionsForRecipe(favorite: Boolean, onFavorite: () -> Unit, onSchedule: () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onFavorite, Modifier.heightIn(min = 48.dp)) {
            AppIcon(R.drawable.ic_heart, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text(if (favorite) "Quitar de favoritas" else "Guardar como favorita")
        }
        TextButton(onSchedule, Modifier.heightIn(min = 48.dp)) {
            AppIcon(R.drawable.ic_calendar_days, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text("Programar")
        }
    }
}

@Composable
fun GuidedCooking(recipe: Recipe, book: RecipeBook, finished: () -> Unit) {
    var step by rememberSaveable(recipe.id) { mutableIntStateOf(0) }
    var showIngredients by rememberSaveable(recipe.id) { mutableStateOf(false) }
    val last = step == recipe.steps.lastIndex
    Page {
        Title(recipe.name)
        Text("Paso ${step + 1} de ${recipe.steps.size} · ${servingsLabel(recipe.servings)}",
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        LinearProgressIndicator(progress = { (step + 1).toFloat() / recipe.steps.size }, modifier = Modifier.fillMaxWidth())
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()) {
            Text(recipe.steps[step], Modifier.padding(22.dp), style = MaterialTheme.typography.headlineMedium)
        }
        Primary(if (last) "He cocinado" else "Siguiente paso") { if (last) finished() else step++ }
        if (step > 0) Secondary("Paso anterior") { step-- }
        TextButton({ showIngredients = !showIngredients }) { Text(if (showIngredients) "Ocultar ingredientes" else "Ver ingredientes") }
        if (showIngredients) recipe.requirements.forEach {
            Text("${it.amount.display()} ${it.unit.label} · ${book.name(it.ingredient)}")
        }
        CookingTimer(recipe.id)
    }
}

@Composable
private fun CookingTimer(recipe: String) {
    var finish by rememberSaveable(recipe) { mutableLongStateOf(0L) }
    var remaining by remember(finish) { mutableLongStateOf((finish - SystemClock.elapsedRealtime()).coerceAtLeast(0)) }
    LaunchedEffect(finish) {
        while (remaining > 0) {
            delay(250)
            remaining = (finish - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        }
    }
    HorizontalDivider()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppIcon(R.drawable.ic_alarm_clock)
        Section("Temporizador")
    }
    if (finish == 0L) {
        FlowActions(*listOf(3, 5, 10).map { minutes ->
            "$minutes min" to { finish = SystemClock.elapsedRealtime() + minutes * 60_000L }
        }.toTypedArray())
    } else {
        val seconds = (remaining + 999) / 1000
        Text(if (remaining == 0L) "Tiempo terminado" else "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60),
            style = MaterialTheme.typography.headlineMedium)
        Secondary(if (remaining == 0L) "Otro temporizador" else "Detener temporizador") { finish = 0L }
    }
}

@Composable
fun ConfirmCooking(
    match: RecipeMatch,
    book: RecipeBook,
    busy: Boolean,
    confirm: (String, List<Deduction>) -> Unit,
) {
    val confirmationId = rememberSaveable(match.recipe.id) { UUID.randomUUID().toString() }
    var amounts by rememberSaveable(match.recipe.id, stateSaver = listSaver<List<String>, String>(
        save = { it }, restore = { it.toList() },
    )) {
        mutableStateOf(match.ingredients.map { it.requirement.amount.min(it.verified).display() })
    }
    var choices by rememberSaveable(match.recipe.id, stateSaver = listSaver<List<Long>, Long>(
        save = { it }, restore = { it.toList() },
    )) {
        mutableStateOf(List(match.ingredients.size) { 0L })
    }
    val amountsParsed = amounts.map(::parseQuantity)
    val plans = match.ingredients.mapIndexed { index, stock ->
        val amount = amountsParsed[index] ?: return@mapIndexed null
        val selected = choices[index]
        val lots = if (selected == 0L) stock.eligible else stock.eligible.filter { it.id == selected }
        allocation(lots, stock.requirement.unit, amount)
    }
    val deductions = plans.filterNotNull().flatMap { it.uses }.map {
        Deduction(it.lot.id, checkNotNull(it.lot.ingredientId), it.baseAmount, it.lot.unit.dimension)
    }
    val canSave = plans.all { it != null && it.stillNeeded.signum() == 0 }
    Page {
        Title("Confirmar lo que usaste")
        Text(match.recipe.name)
        Text("Ajusta las cantidades y elige los lotes. Escribe 0 para un ingrediente que no usaste del inventario.")
        match.ingredients.forEachIndexed { index, stock ->
            val req = stock.requirement
            val plan = plans[index]
            HorizontalDivider()
            Section(book.name(req.ingredient))
            val error = when {
                plan == null -> "Escribe una cantidad igual o mayor que cero."
                plan.stillNeeded.signum() > 0 -> "Faltan ${plan.stillNeeded.display()} ${req.unit.label} en el stock elegido."
                else -> null
            }
            FoodField("Cantidad usada (${req.unit.label})", amounts[index], error, KeyboardType.Decimal) { value ->
                amounts = amounts.mapIndexed { row, old -> if (row == index) value.take(24) else old }
            }
            val lot = stock.eligible.firstOrNull { it.id == choices[index] }
            if (stock.eligible.isNotEmpty() || choices[index] != 0L) {
                Choice("Lote", lot, listOf(null) + stock.eligible, { option ->
                    option?.let { "${it.place.label} · ${it.amountText()} · ${it.date?.formText() ?: "sin fecha"} · Lote ${it.id}" }
                        ?: "Automático, por fecha"
                }) { option -> choices = choices.mapIndexed { row, old -> if (row == index) option?.id ?: 0L else old } }
                if (choices[index] != 0L && lot == null) Text("El lote que elegiste ya no está disponible.")
            }
            plan?.uses?.forEach { use ->
                Text("Se descuentan ${use.lot.unit.fromBase(use.baseAmount).display()} ${use.lot.unit.label} de " +
                    "${use.lot.place.label.lowercase()} · ${use.lot.date?.formText() ?: "sin fecha"} · Lote ${use.lot.id}")
            }
        }
        if (deductions.isEmpty() && canSave) Text("Se registrará la preparación sin descontar alimentos.")
        Primary(if (busy) "Guardando…" else "Guardar preparación", enabled = canSave && !busy) {
            confirm(confirmationId, deductions)
        }
    }
}
