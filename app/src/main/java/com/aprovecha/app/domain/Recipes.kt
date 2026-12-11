package com.aprovecha.app.domain

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.time.LocalDate

@Serializable
enum class RecipeCategory(val label: String) {
    BREAKFAST("Desayunos"), MAIN("Platos de fondo"), SIDES("Acompañantes"), DESSERT("Postres")
}

@Serializable
enum class RecipeCountry(val label: String) {
    AR("Argentina"), BZ("Belice"), BO("Bolivia"), BR("Brasil"), CL("Chile"), CO("Colombia"),
    CR("Costa Rica"), CU("Cuba"), EC("Ecuador"), SV("El Salvador"), GT("Guatemala"), GY("Guyana"),
    HT("Haití"), HN("Honduras"), MX("México"), NI("Nicaragua"), PA("Panamá"), PY("Paraguay"),
    PE("Perú"), PR("Puerto Rico"), DO("República Dominicana"), SR("Surinam"), UY("Uruguay"), VE("Venezuela"),
}

@Serializable
data class Ingredient(val id: String, val name: String, val aliases: List<String> = emptyList()) {
    val names get() = listOf(name) + aliases
}

@Serializable
data class Requirement(val ingredient: String, val quantity: String, val unit: Measure) {
    val amount get() = quantity.toBigDecimal()
}

@Serializable
data class Recipe(
    val id: String,
    val name: String,
    val minutes: Int,
    val servings: Int,
    val requirements: List<Requirement>,
    val steps: List<String>,
    val category: RecipeCategory = RecipeCategory.MAIN,
    val summary: String = "",
    val tip: String = "",
    val country: RecipeCountry? = null,
)

@Serializable
data class RecipeBook(val ingredients: List<Ingredient>, val recipes: List<Recipe>) {
    fun name(id: String) = ingredients.firstOrNull { it.id == id }?.name ?: id
    fun aliases(id: String?) = ingredients.firstOrNull { it.id == id }?.names.orEmpty()

    fun identify(name: String): String? {
        val normalized = normalize(name)
        return ingredients.flatMap { ingredient -> ingredient.names.map { normalize(it) to ingredient.id } }
            .sortedByDescending { it.first.length }
            .firstOrNull { (alias, _) ->
                Regex("(?<![a-z0-9])${Regex.escape(alias)}(?![a-z0-9])").containsMatchIn(normalized)
            }?.second
    }
}

enum class Coverage { COMPLETE, CLOSE, CHECK, MISSING }

data class RequirementStock(
    val requirement: Requirement,
    val eligible: List<Lot>,
    val verified: BigDecimal,
    val needsCheck: Boolean,
) {
    val missing get() = (requirement.amount - verified).max(BigDecimal.ZERO)
}

data class RecipeMatch(
    val recipe: Recipe,
    val ingredients: List<RequirementStock>,
    val coverage: Coverage,
    val priorityLots: List<Lot>,
)

data class Use(val lot: Lot, val baseAmount: BigDecimal)
data class Plan(val uses: List<Use>, val stillNeeded: BigDecimal)

fun allocation(lots: List<Lot>, unit: Measure, amount: BigDecimal): Plan {
    var remaining = unit.base(amount)
    val uses = buildList {
        lots.sortedWith(lotOrder).forEach { lot ->
            if (remaining.signum() <= 0 || lot.unit.dimension != unit.dimension) return@forEach
            val available = lot.quantity?.let(lot.unit::base) ?: return@forEach
            val used = remaining.min(available)
            if (used.signum() > 0) {
                add(Use(lot, used))
                remaining -= used
            }
        }
    }
    return Plan(uses, unit.fromBase(remaining))
}

fun matches(book: RecipeBook, lots: List<Lot>, today: LocalDate): List<RecipeMatch> {
    val byIngredient = lots.filter { it.eligible(today) }.groupBy { it.ingredientId }
    return book.recipes.map { recipe ->
        val ingredients = recipe.requirements.map { requirement ->
            val candidates = byIngredient[requirement.ingredient].orEmpty()
            val compatible = candidates.filter { it.quantity != null && it.unit.dimension == requirement.unit.dimension }
            val verified = compatible.fold(BigDecimal.ZERO) { sum, lot ->
                sum + requirement.unit.fromBase(lot.unit.base(checkNotNull(lot.quantity)))
            }
            RequirementStock(requirement, compatible.sortedWith(lotOrder), verified,
                verified < requirement.amount && compatible.size < candidates.size)
        }
        val missing = ingredients.count { !it.needsCheck && it.missing.signum() > 0 }
        val coverage = when {
            missing > 1 -> Coverage.MISSING
            ingredients.any { it.needsCheck } -> Coverage.CHECK
            missing == 1 -> Coverage.CLOSE
            else -> Coverage.COMPLETE
        }
        val priority = ingredients.mapNotNull { stock ->
            allocation(stock.eligible, stock.requirement.unit, stock.requirement.amount).uses
                .firstOrNull { it.lot.priority(today) }?.lot
        }
        RecipeMatch(recipe, ingredients, coverage, priority)
    }.sortedWith(compareBy<RecipeMatch> { it.coverage.ordinal }.thenByDescending { it.priorityLots.size }
        .thenBy { it.recipe.minutes }.thenBy { it.recipe.id })
}
