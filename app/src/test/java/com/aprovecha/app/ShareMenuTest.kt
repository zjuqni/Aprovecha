package com.aprovecha.app

import com.aprovecha.app.domain.*
import com.aprovecha.app.ui.menuText
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ShareMenuTest {
    private val today = LocalDate.of(2026, 12, 12)
    private val book = RecipeBook(emptyList(), listOf(Recipe("arroz", "Arroz", 25, 2, emptyList(), emptyList())))
    private val meal = PlannedMeal(MealKey(today, MealSlot.DINNER), "arroz", 1)

    @Test fun omitsUnknownAndOutOfWeekMeals() {
        assertNull(menuText(listOf(meal.copy(recipeId = "privado"),
            meal.copy(key = MealKey(today.minusDays(1), MealSlot.LUNCH)),
            meal.copy(key = MealKey(today.plusDays(7), MealSlot.LUNCH))), book, today))
    }

    @Test fun sharesOnlyTheScheduleInOrder() {
        val lunch = meal.copy(key = MealKey(today, MealSlot.LUNCH), servings = 2)
        assertEquals("Menú semanal · Aprovecha\n\nSábado 12 de diciembre\n• Almuerzo · Arroz (2 raciones)\n• Cena · Arroz (1 ración)",
            menuText(listOf(meal, lunch), book, today))
    }
}
