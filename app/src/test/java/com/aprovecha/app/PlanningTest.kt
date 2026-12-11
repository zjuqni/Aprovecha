package com.aprovecha.app

import com.aprovecha.app.domain.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class PlanningTest {
    private val today = LocalDate.of(2026, 12, 6)
    private val recipe = Recipe("arroz", "Arroz", 15, 2,
        listOf(Requirement("arroz", "200", Measure.G)), listOf("Cocer."))
    private val book = RecipeBook(emptyList(), listOf(recipe))

    @Test fun scalesTheSameRecipeForAnyDisplayedServingCount() {
        assertEquals("300", recipe.forServings(3).requirements.single().quantity)
        assertEquals("100", recipe.forServings(1).requirements.single().quantity)
        assertEquals("0.15", recipe.copy(requirements = listOf(Requirement("arroz", "0.1", Measure.KG)))
            .forServings(3).requirements.single().quantity)
    }

    @Test fun reservesStockOnceInChronologicalOrderAndUsesNearestDateFirst() {
        val todayLunch = meal(0, MealSlot.LUNCH)
        val tomorrowLunch = meal(1, MealSlot.LUNCH)
        val lots = listOf(lot(1, "0.08", Measure.KG), lot(2, "70", date = today))
        val gap = weeklyNeeds(listOf(tomorrowLunch, todayLunch), book, lots, today).missing.single()
        assertEquals(ShoppingGap("arroz", Measure.G, BigDecimal("50.00")).amount.display(), gap.amount.display())
        assertEquals("arroz", gap.ingredient)
    }

    @Test fun aFutureMealCannotUseStockThatWillExpireBeforeIt() {
        val gap = weeklyNeeds(listOf(meal(2, MealSlot.DINNER)), book,
            listOf(lot(1, "250", date = today.plusDays(1))), today).missing.single()
        assertEquals("100", gap.amount.display())
    }

    @Test fun flagsUnknownOrIncompatibleStockWithoutGuessingAQuantity() {
        val result = weeklyNeeds(listOf(meal(0, MealSlot.DINNER)), book,
            listOf(lot(1, "25"), lot(2, null), lot(3, "100", Measure.ML)), today)
        assertEquals(setOf("arroz"), result.toCheck)
        assertTrue(result.missing.isEmpty())
    }

    @Test fun ignoresPreparedMealsAndDatesOutsideTheNextSevenDays() {
        val result = weeklyNeeds(listOf(
            meal(-1, MealSlot.LUNCH), meal(7, MealSlot.LUNCH), meal(1, MealSlot.LUNCH).copy(cooked = true),
        ), book, emptyList(), today)
        assertTrue(result.missing.isEmpty())
        assertTrue(result.toCheck.isEmpty())
    }

    private fun meal(offset: Long, slot: MealSlot) =
        PlannedMeal(MealKey(today.plusDays(offset), slot), recipe.id, servings = 1)

    private fun lot(id: Long, amount: String?, unit: Measure = Measure.G, date: LocalDate? = null) =
        Lot(id, id, "Arroz", "arroz", null, amount?.toBigDecimal(), unit, Place.PANTRY, date, LabelType.EXPIRY, false, id)
}
