package com.aprovecha.app.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

enum class MealSlot(val label: String) {
    BREAKFAST("Desayuno"), LUNCH("Almuerzo"), DINNER("Cena")
}

data class MealKey(val date: LocalDate, val slot: MealSlot)
data class PlannedMeal(val key: MealKey, val recipeId: String, val servings: Int, val cooked: Boolean = false)
data class ShoppingGap(val ingredient: String, val unit: Measure, val amount: BigDecimal) {
    val key get() = "$ingredient:${unit.dimension.name}"
}
data class ShoppingNeeds(val missing: List<ShoppingGap>, val toCheck: Set<String>)

fun Recipe.forServings(count: Int): Recipe {
    require(count in 1..8)
    if (count == servings) return this
    return copy(servings = count, requirements = requirements.map { req ->
        val amountInBase = req.unit.base(req.amount) * count.toBigDecimal()
        val scaled = amountInBase.divide(servings.toBigDecimal(), 3, RoundingMode.HALF_UP)
        req.copy(quantity = req.unit.fromBase(scaled).stripTrailingZeros().toPlainString())
    })
}

fun RecipeMatch.shoppingNeeds(): ShoppingNeeds =
    ShoppingNeeds(
        ingredients.filter { !it.needsCheck && it.missing.signum() > 0 }.map {
            ShoppingGap(it.requirement.ingredient, it.requirement.unit, it.missing)
        },
        ingredients.filter { it.needsCheck }.mapTo(linkedSetOf()) { it.requirement.ingredient },
    )

/** Reserves verified stock in meal order, respecting each lot's label date. */
fun weeklyNeeds(meals: List<PlannedMeal>, book: RecipeBook, lots: List<Lot>, today: LocalDate): ShoppingNeeds {
    val recipes = book.recipes.associateBy { it.id }
    val remaining = lots.mapNotNull { lot -> lot.quantity?.let { lot.id to lot.unit.base(it) } }.toMap().toMutableMap()
    val byIngredient = lots.filter { it.active }.groupBy { it.ingredientId }
    val missing = linkedMapOf<String, ShoppingGap>()
    val toCheck = linkedSetOf<String>()

    meals.asSequence().filter { !it.cooked && it.key.date in today..today.plusDays(6) }
        .sortedWith(compareBy<PlannedMeal> { it.key.date }.thenBy { it.key.slot.ordinal })
        .forEach { meal ->
            val recipe = recipes[meal.recipeId]?.forServings(meal.servings) ?: return@forEach
            recipe.requirements.forEach requirement@{ req ->
                val candidates = byIngredient[req.ingredient].orEmpty().filter { it.eligible(meal.key.date) }
                var needed = req.unit.base(req.amount)
                for (lot in candidates.sortedWith(lotOrder)) {
                    if (needed.signum() == 0) break
                    if (lot.unit.dimension != req.unit.dimension) continue
                    val available = remaining[lot.id] ?: continue
                    val use = available.min(needed)
                    remaining[lot.id] = available - use
                    needed -= use
                }
                if (needed.signum() == 0) return@requirement
                if (candidates.any { it.quantity == null || it.unit.dimension != req.unit.dimension }) {
                    toCheck += req.ingredient
                    return@requirement
                }
                val gap = ShoppingGap(req.ingredient, req.unit, req.unit.fromBase(needed))
                val previous = missing[gap.key]
                missing[gap.key] = previous?.let { it.copy(amount = it.amount + it.unit.fromBase(needed)) } ?: gap
            }
        }
    return ShoppingNeeds(missing.values.toList(), toCheck)
}
