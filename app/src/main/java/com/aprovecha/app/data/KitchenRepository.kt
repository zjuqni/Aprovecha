package com.aprovecha.app.data

import androidx.room.withTransaction
import com.aprovecha.app.domain.*
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

const val HOME_KITCHEN = "home"
const val DEMO_KITCHEN = "demo"
const val DEMO_YOGURT_BARCODE = "2000000000015"

data class LotInput(
    val name: String,
    val ingredientId: String? = null,
    val barcode: String? = null,
    val quantity: BigDecimal? = null,
    val unit: Measure = Measure.G,
    val place: Place = Place.FRIDGE,
    val date: LocalDate? = null,
    val label: LabelType = LabelType.UNKNOWN,
    val soon: Boolean = false,
    val lotId: Long? = null,
    val productId: Long? = null,
    val shoppingId: String? = null,
    val photo: String? = null,
    val packageSize: PackageSize? = null,
)

data class Deduction(
    val lotId: Long,
    val ingredientId: String,
    val amountInBase: BigDecimal,
    val dimension: Dimension,
)

class StockChanged : IllegalStateException()

class KitchenRepository(
    private val db: KitchenDatabase,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    private val dao = db.kitchenDao()
    private val planning = db.planningDao()
    val activeKitchen = dao.activeKitchen()
    fun lots(kitchen: String) = dao.watchLots(kitchen).map { stored -> stored.map(StoredLot::domain) }
    fun recent(kitchen: String) = dao.recent(kitchen)
    fun savedProducts(kitchen: String) = dao.savedProducts(kitchen)
    suspend fun knownProduct(kitchen: String, barcode: String) =
        dao.productByBarcode(kitchen, barcode, equivalentTradeCodes(barcode))

    fun extras(kitchen: String) = combine(
        planning.shopping(kitchen), planning.meals(kitchen), planning.favorites(kitchen), planning.history(kitchen),
    ) { shopping, meals, favorites, history ->
        KitchenExtras(shopping, meals.map(MealRow::asMeal), favorites.toSet(), history)
    }

    suspend fun editShopping(previous: String?, item: ShoppingRow) = db.withTransaction {
        require(item.name.isNotBlank() && (item.amount?.signum() ?: 1) > 0)
        planning.put(item)
        if (previous != null && previous != item.id) planning.remove(item.kitchenId, previous)
    }

    suspend fun setBought(kitchen: String, id: String, checked: Boolean) = db.withTransaction {
        val item = planning.shoppingItem(kitchen, id) ?: return@withTransaction
        if (checked && id.startsWith("gap:")) {
            planning.put(item.copy(id = UUID.randomUUID().toString(), checked = true))
            planning.remove(kitchen, id)
        } else {
            planning.check(kitchen, id, checked)
        }
    }
    suspend fun deleteShopping(kitchen: String, id: String) = planning.remove(kitchen, id)

    suspend fun addGaps(kitchen: String, gaps: List<ShoppingGap>, names: Map<String, String>) = db.withTransaction {
        gaps.forEach { gap ->
            val id = "gap:${gap.key}"
            val listed = planning.shoppingFor(kitchen, gap.ingredient).filter { it.unit.dimension == gap.unit.dimension }
            val covered = listed.fold(BigDecimal.ZERO) { sum, item ->
                sum + (item.amount?.let(item.unit::base) ?: BigDecimal.ZERO)
            }
            val additional = gap.unit.base(gap.amount) - covered
            if (additional.signum() <= 0) return@forEach
            val pending = listed.filter { !it.checked && it.amount != null }
                .minWithOrNull(compareBy<ShoppingRow> { it.id != id }.thenBy { it.id })
            if (pending == null) {
                planning.put(ShoppingRow(kitchen, id, names.getValue(gap.ingredient), gap.ingredient,
                    gap.unit.fromBase(additional).toPlainString(), gap.unit, false))
            } else {
                val amount = checkNotNull(pending.amount) + pending.unit.fromBase(additional)
                planning.put(pending.copy(quantity = amount.toPlainString()))
            }
        }
    }

    suspend fun schedule(kitchen: String, meal: PlannedMeal) {
        require(meal.servings in 1..8)
        planning.putMeal(MealRow(kitchen, meal.key.date.toString(), meal.key.slot, meal.recipeId, meal.servings, false))
    }

    suspend fun removeMeal(kitchen: String, key: MealKey) = planning.dropMeal(kitchen, key.date.toString(), key.slot)

    suspend fun setFavorite(kitchen: String, recipe: String, favorite: Boolean) {
        if (favorite) planning.favorite(FavoriteRow(kitchen, recipe))
        else planning.unfavorite(kitchen, recipe)
    }

    suspend fun open(kitchen: String, reset: Boolean = false) = db.withTransaction {
        require(kitchen == HOME_KITCHEN || kitchen == DEMO_KITCHEN)
        if (reset && kitchen == DEMO_KITCHEN) dao.deleteKitchen(kitchen)
        if (dao.kitchen(kitchen) == null) {
            dao.insertKitchen(KitchenRow(kitchen, if (kitchen == DEMO_KITCHEN) "Cocina de ejemplo" else "Mi cocina"))
            if (kitchen == DEMO_KITCHEN) seedDemo()
        }
        dao.select(ActiveKitchenRow(kitchenId = kitchen))
    }

    suspend fun save(kitchen: String, input: LotInput): Long = db.withTransaction {
        val item = input.shoppingId?.let { planning.shoppingItem(kitchen, it)?.takeIf(ShoppingRow::checked) ?: throw StockChanged() }
        val id = saveLot(kitchen, input)
        if (item != null) planning.remove(kitchen, item.id)
        id
    }

    private suspend fun saveLot(kitchen: String, input: LotInput): Long {
        require(input.name.isNotBlank() && (input.quantity?.signum() ?: 0) >= 0)
        val oldLot = input.lotId?.let { dao.lot(kitchen, it) ?: throw StockChanged() }
        val barcode = input.barcode?.takeIf { it.isNotBlank() }
        val associated = if (barcode != null) {
            knownProduct(kitchen, barcode)
        } else {
            val id = input.productId ?: oldLot?.row?.productId
            id?.let { dao.product(kitchen, it) }?.takeIf {
                it.barcode == null && (oldLot == null || it.name == input.name.trim() && it.ingredientId == input.ingredientId)
            }
        }
        val changed = ProductRow(
            id = associated?.id ?: 0, kitchenId = kitchen, name = input.name.trim(),
            ingredientId = input.ingredientId, barcode = associated?.barcode ?: barcode,
            lastUnit = input.unit, updatedAt = clock.millis(),
            photo = input.photo ?: associated?.photo,
            packageAmount = input.packageSize?.amount ?: associated?.packageAmount,
            packageUnit = input.packageSize?.unit ?: associated?.packageUnit,
        )
        val productId = if (associated == null) dao.insertProduct(changed) else {
            dao.updateProduct(changed)
            associated.id
        }
        val lot = LotRow(
            id = oldLot?.row?.id ?: 0, productId = productId,
            quantity = input.quantity?.toPlainString(), unit = input.unit, place = input.place,
            labelDate = input.date?.toString(), dateType = input.label, useSoon = input.soon,
            addedAt = oldLot?.row?.addedAt ?: clock.millis(),
        )
        if (oldLot == null) return dao.insertLot(lot)
        dao.updateLot(lot)
        return lot.id
    }

    suspend fun toggleSoon(kitchen: String, lotId: Long) = db.withTransaction {
        val row = dao.lot(kitchen, lotId)?.row ?: throw StockChanged()
        dao.updateLot(row.copy(useSoon = !row.useSoon))
    }

    suspend fun relocate(kitchen: String, lotId: Long, from: Place, to: Place) = db.withTransaction {
        val stored = dao.lot(kitchen, lotId) ?: throw StockChanged()
        if (!stored.domain().active) throw StockChanged()
        if (stored.row.place == to) return@withTransaction
        if (stored.row.place != from) throw StockChanged()
        dao.updateLot(stored.row.copy(place = to))
    }

    suspend fun move(kitchen: String, lotId: Long, id: String, kind: Movement, amount: BigDecimal?) = db.withTransaction {
        if (dao.confirmed(kitchen, id)) return@withTransaction
        require(kind != Movement.COOKED)
        val stored = dao.lot(kitchen, lotId) ?: throw StockChanged()
        val lot = stored.domain()
        if (!lot.active) throw StockChanged()
        val next = when (kind) {
            Movement.USED -> {
                require(amount != null && amount.signum() > 0)
                val current = lot.quantity ?: throw StockChanged()
                if (amount > current) throw StockChanged()
                current - amount
            }
            else -> BigDecimal.ZERO
        }
        dao.updateLot(stored.row.copy(quantity = next.toPlainString()))
        dao.insertPreparation(PreparationRow(kitchen, id, null, kind, clock.millis()))
        val removed = if (kind == Movement.USED) amount else lot.quantity
        dao.insertMovements(listOf(MovementRow(kitchen, id, lotId, removed?.toPlainString(), lot.unit)))
    }

    suspend fun cook(kitchen: String, confirmationId: String, recipeId: String, deductions: List<Deduction>, meal: MealKey? = null) =
        db.withTransaction {
            if (dao.confirmed(kitchen, confirmationId)) return@withTransaction
            require(deductions.map { it.lotId }.distinct().size == deductions.size)
            val today = LocalDate.now(clock)
            val updates = deductions.map { deduction ->
                val stored = dao.lot(kitchen, deduction.lotId) ?: throw StockChanged()
                val lot = stored.domain()
                val current = lot.quantity ?: throw StockChanged()
                val amount = lot.unit.fromBase(deduction.amountInBase)
                if (!lot.eligible(today) || lot.ingredientId != deduction.ingredientId ||
                    lot.unit.dimension != deduction.dimension || amount.signum() <= 0 || amount > current
                ) throw StockChanged()
                stored.row.copy(quantity = (current - amount).toPlainString()) to
                    MovementRow(kitchen, confirmationId, lot.id, amount.toPlainString(), lot.unit)
            }
            dao.insertPreparation(PreparationRow(kitchen, confirmationId, recipeId, Movement.COOKED, clock.millis()))
            updates.forEach { dao.updateLot(it.first) }
            dao.insertMovements(updates.map { it.second })
            if (meal != null && planning.finishMeal(kitchen, meal.date.toString(), meal.slot, recipeId) == 0) throw StockChanged()
        }

    private suspend fun seedDemo() {
        val today = LocalDate.now(clock)
        suspend fun add(name: String, ingredient: String, quantity: String?, unit: Measure = Measure.G,
                        place: Place = Place.FRIDGE, days: Long? = null, soon: Boolean = false, product: Long? = null): Long {
            val id = saveLot(DEMO_KITCHEN, LotInput(name, ingredient, quantity = quantity?.toBigDecimal(), unit = unit,
                place = place, date = days?.let(today::plusDays), label = LabelType.BEST_BEFORE, soon = soon, productId = product))
            return checkNotNull(dao.lot(DEMO_KITCHEN, id)).row.productId
        }
        // Local fixture for an offline scan. It has no lot until the user adds one.
        dao.insertProduct(ProductRow(kitchenId = DEMO_KITCHEN, name = "Yogur natural", ingredientId = "yogur",
            barcode = DEMO_YOGURT_BARCODE, lastUnit = Measure.G, updatedAt = clock.millis()))
        val tomato = add("Tomate", "tomate", "90", days = 2, soon = true)
        add("Tomate", "tomate", "185", days = 8, product = tomato)
        add("Huevos", "huevo", "2", Measure.UNIT)
        add("Queso fresco", "queso", "65", days = 7)
        add("Plátano", "platano", "140")
        add("Avena", "avena", "75", place = Place.PANTRY)
        add("Zanahoria", "zanahoria", null)
        add("Arvejas", "arvejas", "70", place = Place.FREEZER)
        add("Leche", "leche", "180", Measure.ML, days = -1)
        planning.put(ShoppingRow(DEMO_KITCHEN, "demo:pasta", "Pasta", "pasta", "160", Measure.G, false))
        planning.putMeal(MealRow(DEMO_KITCHEN, today.plusDays(1).toString(), MealSlot.LUNCH, "pasta", 2, false))
    }
}
