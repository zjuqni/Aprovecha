package com.aprovecha.app.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aprovecha.app.data.*
import com.aprovecha.app.domain.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID

data class InventoryState(
    val kitchen: String? = null,
    val loading: Boolean = true,
    val error: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val lots: List<Lot> = emptyList(),
    val recent: List<ProductRow> = emptyList(),
    val extras: KitchenExtras = KitchenExtras(),
)

@Serializable
data class FoodDraft(
    val lotId: Long? = null,
    val productId: Long? = null,
    val name: String = "",
    val ingredientId: String? = null,
    val quantity: String = "",
    val unit: Measure = Measure.G,
    val place: Place = Place.FRIDGE,
    val date: String = "",
    val label: LabelType = LabelType.UNKNOWN,
    val soon: Boolean = false,
    val barcode: String = "",
    val token: String = UUID.randomUUID().toString(),
    val shoppingId: String? = null,
    val photo: String? = null,
    val packageSize: PackageSize? = null,
    val quantityOptions: List<String> = emptyList(),
) {
    fun input() = LotInput(name, ingredientId, barcode, parseQuantity(quantity), unit, place,
        readManualDate(date), label, soon, lotId, productId, shoppingId, photo, packageSize)

    fun problems(): Map<String, String> = buildMap {
        if (name.isBlank()) put("name", "Escribe el nombre del alimento.")
        if (quantity.isNotBlank() && parseQuantity(quantity) == null) {
            put("quantity", "Escribe una cantidad igual o mayor que cero.")
        }
        if (date.isNotBlank() && readManualDate(date) == null) {
            put("date", "Escribe una fecha válida en DD/MM/AAAA.")
        }
    }
}

@Serializable
private data class RetainedDraft(val current: FoodDraft, val original: FoodDraft?)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class KitchenViewModel(
    private val repository: KitchenRepository,
    private val saved: SavedStateHandle,
    private val catalog: ProductCatalog,
    private val recipes: RecipeBook,
    val groceries: List<Grocery> = emptyList(),
    private val currentDate: () -> LocalDate = LocalDate::now,
) : ViewModel() {
    private val reload = MutableStateFlow(0)
    private val date = flow {
        while (true) {
            emit(currentDate())
            delay(30_000)
        }
    }.distinctUntilChanged()
    val inventory = reload.flatMapLatest {
        repository.activeKitchen.flatMapLatest { kitchen ->
            if (kitchen == null) flowOf(InventoryState(loading = false))
            else combine(repository.lots(kitchen), repository.recent(kitchen), date, repository.extras(kitchen)) { lots, recent, today, extras ->
                InventoryState(kitchen = kitchen, loading = false, today = today, lots = lots, recent = recent, extras = extras)
            }.onStart { emit(InventoryState(kitchen = kitchen)) }
        }.catch { emit(InventoryState(loading = false, error = true)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryState())

    val savedProducts = repository.activeKitchen.flatMapLatest { kitchen ->
        if (kitchen == null) flowOf(emptyList()) else repository.savedProducts(kitchen)
    }

    private fun restored(key: String): FoodDraft? = saved.get<String>(key)?.let { Json.decodeFromString(it) }

    private val _draft = MutableStateFlow(restored("draft"))
    val draft = _draft.asStateFlow()
    private var original = restored("original")
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _codeStatus = MutableStateFlow<CodeStatus>(CodeStatus.Idle)
    val codeStatus = _codeStatus.asStateFlow()
    private val _dateReading = MutableStateFlow<DateReading?>(null)
    val dateReading = _dateReading.asStateFlow()
    private var lookup: Job? = null

    fun retryInventory() { reload.value++ }
    fun dismissMessage() { _message.value = null }

    fun open(kitchen: String, reset: Boolean = false) = execute {
        repository.open(kitchen, reset)
        if (reset) saved.remove<String>(retainedKey(kitchen, null))
        dropCurrentDraft()
    }

    fun begin(lot: Lot? = null, purchase: ShoppingRow? = null) {
        if (_draft.value?.let { it.lotId == lot?.id && it.shoppingId == purchase?.id } == true) return
        resetScan()
        val kitchen = inventory.value.kitchen ?: return
        val key = retainedKey(kitchen, lot?.id, purchase?.id)
        val kept = saved.remove<String>(key)?.let { Json.decodeFromString<RetainedDraft>(it) }
        if (kept != null) {
            original = kept.original
            saved["original"] = kept.original?.let { Json.encodeToString(it) }
            setDraft(kept.current)
            return
        }
        val value = when {
            lot != null -> FoodDraft(
                lot.id, lot.productId, lot.name, lot.ingredientId, lot.quantity?.display().orEmpty(),
                lot.unit, lot.place, lot.date?.formText().orEmpty(), lot.label, lot.soon, lot.code.orEmpty(),
                photo = lot.photo, packageSize = lot.packageSize,
            )
            purchase != null -> FoodDraft(
                name = purchase.name, ingredientId = purchase.ingredientId, quantity = purchase.amount?.display().orEmpty(),
                unit = purchase.unit, shoppingId = purchase.id,
            )
            else -> FoodDraft()
        }
        startDraft(value)
    }

    private fun startDraft(value: FoodDraft) {
        original = value
        saved["original"] = Json.encodeToString(value)
        setDraft(value)
    }

    fun dirty() = _draft.value != original

    fun keepDraft() {
        val kitchen = inventory.value.kitchen ?: return
        val current = _draft.value ?: return
        saved[retainedKey(kitchen, current.lotId, current.shoppingId)] = Json.encodeToString(RetainedDraft(current, original))
        dropCurrentDraft()
    }

    private fun retainedKey(kitchen: String, lot: Long?, shopping: String? = null) =
        "retained:$kitchen:${lot ?: shopping?.let { "shopping:$it" } ?: "new"}"

    fun edit(transform: (FoodDraft) -> FoodDraft) = _draft.value?.let { setDraft(transform(it)) }

    fun repeatProduct(product: ProductRow) {
        resetScan()
        val size = product.packageSize
        edit {
            it.copy(productId = product.id, name = product.name,
                quantity = it.quantity.ifBlank { size?.amount.orEmpty() },
                unit = if (it.quantity.isBlank()) size?.unit ?: product.lastUnit else it.unit,
                ingredientId = product.ingredientId, barcode = product.barcode.orEmpty(),
                photo = product.photo, packageSize = size, quantityOptions = emptyList())
        }
        if (product.barcode != null) {
            _codeStatus.value = CodeStatus.Resolved(LookupResult.Found(
                ProductSuggestion(product.name, null, product, product.barcode, product.photo, size),
            ))
        }
    }

    fun chooseGrocery(product: Grocery) {
        lookup?.cancel()
        val hasCode = _draft.value?.barcode?.isNotBlank() == true
        if (hasCode) _codeStatus.value = CodeStatus.ReadyToSave
        else _codeStatus.value = CodeStatus.Idle
        edit {
            val measuredUnit = if (it.quantity.isBlank()) it.packageSize?.unit?.takeIf { hasCode } ?: product.unit else it.unit
            it.copy(
                productId = it.productId.takeIf { hasCode },
                name = if (hasCode) it.name.ifBlank { product.name } else product.name,
                ingredientId = product.ingredient,
                photo = if (hasCode) it.photo ?: product.photo else product.photo,
                packageSize = it.packageSize.takeIf { hasCode },
                unit = measuredUnit,
                place = product.place,
                quantityOptions = product.sizes.takeIf { measuredUnit == product.unit }.orEmpty(),
            )
        }
    }

    suspend fun searchProducts(query: String, inEcuador: Boolean) = catalog.search(query, inEcuador)

    fun chooseCatalogProduct(suggestion: ProductSuggestion) {
        lookup?.cancel()
        _codeStatus.value = CodeStatus.Idle
        val ingredient = suggestion.name?.let(recipes::identify)
        val reference = groceries.firstOrNull { it.ingredient != null && it.ingredient == ingredient }
        edit {
            it.copy(
                productId = null, barcode = suggestion.code.orEmpty(),
                name = suggestedName(suggestion)?.take(120) ?: it.name, ingredientId = ingredient,
                place = reference?.place ?: it.place, photo = suggestion.photo, packageSize = suggestion.size,
                quantityOptions = emptyList(),
                quantity = it.quantity.ifBlank { suggestion.size?.amount.orEmpty() },
                unit = if (it.quantity.isBlank()) suggestion.size?.unit ?: reference?.unit ?: it.unit else it.unit,
            )
        }
    }

    fun readCode(raw: String) {
        val code = barcodeText(raw) ?: return
        val kitchen = inventory.value.kitchen ?: return
        val current = _draft.value ?: return
        lookup?.cancel()
        val token = current.token
        val equivalentCodes = equivalentTradeCodes(code)
        edit {
            val sameCode = it.barcode in equivalentCodes
            it.copy(barcode = code, productId = it.productId.takeIf { sameCode },
                packageSize = it.packageSize.takeIf { sameCode },
                photo = it.photo.takeIf { source -> sameCode || source?.startsWith("file:") == true })
        }
        _codeStatus.value = CodeStatus.Loading
        lookup = viewModelScope.launch {
            val result = try {
                val local = repository.knownProduct(kitchen, code)
                if (local != null) LookupResult.Found(ProductSuggestion(local.name, null, local, local.barcode, local.photo, local.packageSize))
                else catalog.lookup(code)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                LookupResult.Temporary
            }
            val latest = _draft.value
            if (latest?.token != token || latest.barcode != code) return@launch
            val suggestion = when (result) {
                is LookupResult.Found -> result.suggestion
                is LookupResult.Partial -> result.suggestion
                else -> null
            }
            if (suggestion?.name != null && latest.name.isBlank()) applySuggestion(suggestion)
            _codeStatus.value = CodeStatus.Resolved(result)
        }
    }

    fun applySuggestion(suggestion: ProductSuggestion) = edit {
        it.copy(name = suggestedName(suggestion)?.take(120) ?: it.name,
            ingredientId = it.ingredientId ?: suggestion.local?.ingredientId ?: suggestion.name?.let(recipes::identify),
            productId = suggestion.local?.id ?: it.productId,
            photo = suggestion.photo ?: it.photo, packageSize = suggestion.size ?: it.packageSize,
            quantity = it.quantity.ifBlank { suggestion.size?.amount.orEmpty() },
            unit = if (it.quantity.isBlank()) suggestion.size?.unit ?: suggestion.local?.lastUnit ?: it.unit else it.unit)
    }

    fun readPackaging(lines: List<TextLine>): PackagingFields =
        packagingFields(lines) { recipes.identify(it) != null }

    fun applyPackaging(token: String, name: String, size: PackageSize?, photo: String?) {
        if (_draft.value?.token != token) return
        lookup?.cancel()
        edit {
            it.copy(
                name = name.trim().take(120),
                ingredientId = recipes.identify(name) ?: it.ingredientId,
                photo = photo ?: it.photo,
                packageSize = size ?: it.packageSize,
                unit = if (it.quantity.isBlank()) size?.unit ?: it.unit else it.unit,
                quantity = it.quantity.ifBlank { size?.amount.orEmpty() },
                quantityOptions = if (size != null && it.quantity.isBlank()) emptyList() else it.quantityOptions,
            )
        }
        if (_draft.value?.barcode?.isNotBlank() == true) _codeStatus.value = CodeStatus.ReadyToSave
    }

    fun forgetDraftCode() {
        lookup?.cancel()
        _codeStatus.value = CodeStatus.Idle
        edit { it.copy(barcode = "", productId = null) }
    }

    fun applyPhoto(token: String, photo: String) {
        edit { if (it.token == token) it.copy(photo = photo) else it }
    }

    fun readDate(lines: List<TextLine>) { _dateReading.value = parsePrintedDates(lines) }
    fun clearDateReading() { _dateReading.value = null }

    fun confirmDate(date: LocalDate, label: LabelType) {
        edit { it.copy(date = date.formText(), label = label) }
        clearDateReading()
    }

    private fun resetScan() {
        lookup?.cancel()
        _codeStatus.value = CodeStatus.Idle
        clearDateReading()
    }

    private fun setDraft(value: FoodDraft?) {
        _draft.value = value
        saved["draft"] = value?.let { Json.encodeToString(it) }
    }

    fun clearDraft() {
        val kitchen = inventory.value.kitchen
        if (kitchen != null) saved.remove<String>(retainedKey(kitchen, _draft.value?.lotId, _draft.value?.shoppingId))
        dropCurrentDraft()
    }

    private fun dropCurrentDraft() {
        resetScan()
        setDraft(null)
        original = null
        saved["original"] = null as String?
    }

    fun saveFood(addAnother: Boolean = false, done: () -> Unit = {}) {
        val kitchen = inventory.value.kitchen ?: return
        val food = _draft.value ?: return
        if (food.problems().isNotEmpty()) return
        execute {
            repository.save(kitchen, food.input())
            clearDraft()
            if (addAnother && food.lotId == null && food.shoppingId == null) {
                startDraft(FoodDraft(place = food.place))
                _message.value = "${food.name.trim()} guardado."
            } else {
                done()
            }
        }
    }

    fun toggle(lot: Lot) {
        val kitchen = inventory.value.kitchen ?: return
        execute { repository.toggleSoon(kitchen, lot.id) }
    }

    fun relocate(lot: Lot, destination: Place, done: () -> Unit) {
        val kitchen = inventory.value.kitchen ?: return
        execute {
            repository.relocate(kitchen, lot.id, lot.place, destination)
            done()
            _message.value = "Lote movido a ${destination.label.lowercase()}."
        }
    }

    fun movement(lot: Lot, id: String, kind: Movement, quantity: String, done: () -> Unit) {
        val kitchen = inventory.value.kitchen ?: return
        execute {
            repository.move(kitchen, lot.id, id, kind, parseQuantity(quantity))
            done()
        }
    }

    fun cook(recipe: String, id: String, deductions: List<Deduction>, meal: MealKey? = null, done: () -> Unit) {
        val kitchen = inventory.value.kitchen ?: return
        execute {
            repository.cook(kitchen, id, recipe, deductions, meal)
            done()
            _message.value = "Preparación guardada."
        }
    }

    fun saveShopping(name: String, quantity: String, unit: Measure, item: ShoppingRow?, done: () -> Unit) {
        val kitchen = inventory.value.kitchen ?: return
        val clean = name.trim()
        if (clean.isEmpty()) return
        execute {
            val linked = recipes.identify(clean)
            // A generated row keeps its identity while its ingredient and unit dimension stay compatible.
            val reuse = item?.takeIf { !it.id.startsWith("gap:") ||
                (linked == it.ingredientId && unit.dimension == it.unit.dimension) }
            val row = ShoppingRow(kitchen, reuse?.id ?: UUID.randomUUID().toString(), clean, linked,
                parseQuantity(quantity)?.toPlainString(), unit, item?.checked ?: false)
            repository.editShopping(item?.id, row)
            done()
        }
    }

    fun setBought(item: ShoppingRow, bought: Boolean) = execute {
        repository.setBought(item.kitchenId, item.id, bought)
    }

    fun deleteShopping(item: ShoppingRow) = execute { repository.deleteShopping(item.kitchenId, item.id) }

    fun addGaps(needs: ShoppingNeeds, done: (() -> Unit)? = null) {
        val kitchen = inventory.value.kitchen ?: return
        if (needs.missing.isEmpty()) return
        execute {
            repository.addGaps(kitchen, needs.missing, needs.missing.associate { it.ingredient to recipes.name(it.ingredient) })
            if (done != null) done() else _message.value = "Lista de compra actualizada."
        }
    }

    fun schedule(meal: PlannedMeal, done: () -> Unit) {
        val kitchen = inventory.value.kitchen ?: return
        execute {
            repository.schedule(kitchen, meal)
            done()
        }
    }

    fun removeMeal(key: MealKey) {
        val kitchen = inventory.value.kitchen ?: return
        execute { repository.removeMeal(kitchen, key) }
    }

    fun favorite(recipeId: String, favorite: Boolean) {
        val kitchen = inventory.value.kitchen ?: return
        execute { repository.setFavorite(kitchen, recipeId, favorite) }
    }

    private fun execute(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: StockChanged) {
                _message.value = "El stock cambió. Revisa el lote y la cantidad."
            } catch (_: Exception) {
                _message.value = "No se pudo completar la operación. Intenta de nuevo."
            } finally {
                _busy.value = false
            }
        }
    }
}
