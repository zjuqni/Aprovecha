package com.aprovecha.app

import com.aprovecha.app.domain.*
import com.aprovecha.app.ui.PhotoCredit
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate

class RecipesTest {
    private val today = LocalDate.of(2026, 12, 6)
    private val yogurt = recipe("yogur", 6, Requirement("yogur", "125", Measure.G))
    private val tomato = recipe("tomate", 10, Requirement("tomate", "150", Measure.G))
    private val fruit = recipe("fruta", 7, Requirement("platano", "200", Measure.G), Requirement("yogur", "25", Measure.G))

    @Test fun dateThresholdAndManualPriority() {
        assertEquals(DateStatus.SOON, lot(date = today).status(today))
        assertEquals(DateStatus.SOON, lot(date = today.plusDays(3)).status(today))
        assertEquals(DateStatus.CURRENT, lot(date = today.plusDays(4)).status(today))
        assertEquals(DateStatus.EXPIRED, lot(date = today.minusDays(1)).status(today))
        assertEquals(DateStatus.REVIEW, lot(date = today.minusDays(1), label = LabelType.BEST_BEFORE).status(today))
        assertEquals(DateStatus.REVIEW, lot(date = today.minusDays(1), label = LabelType.UNKNOWN).status(today))
        assertFalse(lot(date = today.minusDays(1), soon = true).priority(today))
        assertTrue(lot(soon = true).priority(today))
        assertFalse(lot(date = today, label = LabelType.UNKNOWN).priority(today))
        assertTrue(lot(date = today, label = LabelType.UNKNOWN).eligible(today))
    }

    @Test fun compatibleUnitsAndFallbackCoverage() {
        assertEquals(Coverage.COMPLETE, rank(listOf(yogurt), listOf(lot(amount = "0.125", unit = Measure.KG))).single().coverage)
        assertEquals(Coverage.CHECK, rank(listOf(yogurt), listOf(lot(unit = Measure.ML))).single().coverage)
        assertEquals(Coverage.CHECK, rank(listOf(yogurt), listOf(lot(amount = null))).single().coverage)
        assertEquals(Coverage.CLOSE, rank(listOf(yogurt), listOf(lot(amount = "0"))).single().coverage)
        val close = rank(listOf(yogurt), listOf(lot(amount = "120.5"))).single()
        assertEquals(BigDecimal("4.5"), close.ingredients.single().missing)
        assertEquals(Coverage.MISSING, rank(listOf(fruit), emptyList()).single().coverage)
    }

    @Test fun allocationUsesEarliestEligibleDateThenAgeAndExactAmounts() {
        val first = lot(id = 7, amount = "0.080", unit = Measure.KG, date = today.plusDays(1), added = 10)
        val tie = lot(id = 8, amount = "88", date = today.plusDays(1), added = 11)
        val later = lot(id = 2, amount = "50", date = today.plusDays(9))
        val expired = lot(id = 1, amount = "99", date = today.minusDays(1))
        val unknown = lot(id = 3, amount = null)
        val match = rank(listOf(yogurt), listOf(later, tie, first, expired, unknown)).single()
        val plan = allocation(match.ingredients.single().eligible, Measure.G, BigDecimal("125"))
        assertEquals(listOf(7L, 8L), plan.uses.map { it.lot.id })
        assertEquals(listOf("80", "45"), plan.uses.map { it.baseAmount.display() })
        assertEquals(0, plan.stillNeeded.signum())
    }

    @Test fun recommendationsChangeAfterCookingAndTiesAreStable() {
        val quick = lot(date = today)
        val tomatoes = lot(id = 2, ingredient = "tomate", amount = "185", soon = true)
        val current = listOf(quick, tomatoes)
        assertEquals("yogur", rank(listOf(tomato, yogurt), current).first().recipe.id)
        val after = listOf(quick.copy(quantity = BigDecimal("25")), tomatoes)
        assertEquals("tomate", rank(listOf(tomato, yogurt), after).first().recipe.id)
        assertEquals(Coverage.CLOSE, rank(listOf(yogurt), after).single().coverage)
        assertEquals(listOf("a", "b"), rank(listOf(yogurt.copy(id = "b"), yogurt.copy(id = "a")), current).map { it.recipe.id })
    }

    @Test fun localCatalogIsConsistentAndAliasesIgnoreAccents() {
        val book = Json.decodeFromString<RecipeBook>(File("src/main/assets/recipes.json").readText())
        assertEquals(56, book.recipes.size)
        assertEquals(book.recipes.size, book.recipes.map { it.id }.distinct().size)
        assertEquals(RecipeCountry.entries.toSet(), book.recipes.mapNotNull(Recipe::country).toSet())
        assertEquals(7, book.recipes.count { it.country == RecipeCountry.EC })
        assertTrue(book.recipes.all { it.tip.isNotBlank() && it.summary.isNotBlank() })
        assertTrue(book.recipes.all { recipe ->
            recipe.requirements.all { req -> book.ingredients.any { it.id == req.ingredient } && req.amount.signum() > 0 } &&
                recipe.requirements.map { it.ingredient }.distinct().size == recipe.requirements.size && recipe.steps.isNotEmpty()
        })
        assertEquals("platano", book.identify("Plátano maduro"))
        assertEquals("arroz_cocido", book.identify("Arroz cocido"))
    }

    @Test fun regionalRecipesHavePackagedPhotosWithCredits() {
        val book = Json.decodeFromString<RecipeBook>(File("src/main/assets/recipes.json").readText())
        val credits = Json.decodeFromString<List<PhotoCredit>>(File("src/main/assets/licenses/food_photos.json").readText())
            .associateBy(PhotoCredit::id)
        val regional = book.recipes.filter { it.country != null && (it.country != RecipeCountry.EC || it.id == "encebollado") }
        assertEquals(24, regional.size)
        regional.forEach { recipe ->
            val credit = credits.getValue(recipe.id)
            assertTrue(credit.author.isNotBlank() && credit.license.isNotBlank())
            assertTrue(credit.source.startsWith("https://commons.wikimedia.org/wiki/File:"))
            assertTrue(credit.licenseUrl.startsWith("https://"))
            assertTrue(credit.assets.isNotEmpty() && credit.assets.all {
                File("src/main/res/drawable-nodpi", it).isFile
            })
        }
    }

    private fun rank(recipes: List<Recipe>, stock: List<Lot>) = matches(RecipeBook(emptyList(), recipes), stock, today)

    private fun recipe(id: String, time: Int, vararg needs: Requirement) =
        Recipe(id, id, time, 1, needs.toList(), listOf("Cocinar."))

    private fun lot(
        id: Long = 1,
        ingredient: String = "yogur",
        amount: String? = "150",
        unit: Measure = Measure.G,
        date: LocalDate? = null,
        label: LabelType = LabelType.EXPIRY,
        soon: Boolean = false,
        added: Long = 0,
    ) = Lot(id, id, ingredient, ingredient, null, amount?.toBigDecimal(), unit, Place.FRIDGE, date, label, soon, added)
}
