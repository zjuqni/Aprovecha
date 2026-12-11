package com.aprovecha.app

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aprovecha.app.data.*
import com.aprovecha.app.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class PlanningPersistenceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @get:Rule val migrations = MigrationTestHelper(instrumentation, KitchenDatabase::class.java)

    @Test fun upgradesV1AndKeepsKitchenProductsLotsAndMovements() = runTest {
        val name = "migration-v1-v3"
        context.deleteDatabase(name)
        migrations.createDatabase(name, 1).apply {
            execSQL("INSERT INTO kitchens VALUES ('home', 'Mi cocina')")
            execSQL("INSERT INTO active_kitchen VALUES (1, 'home')")
            execSQL("INSERT INTO products VALUES (1, 'home', 'Tomate', 'tomate', '0000000000001', 'G', 5)")
            execSQL("INSERT INTO lots VALUES (10, 1, '125.5', 'G', 'FRIDGE', '2027-01-20', 'EXPIRY', 1, 5)")
            execSQL("INSERT INTO preparations VALUES ('home', 'v1', NULL, 'USED', 5)")
            execSQL("INSERT INTO movements VALUES ('home', 'v1', 10, '10', 'G')")
            close()
        }
        migrations.runMigrationsAndValidate(name, 3, true, MIGRATION_1_2, MIGRATION_2_3).close()
        val db = Room.databaseBuilder(context, KitchenDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
        try {
            val kitchen = KitchenRepository(db)
            assertEquals("home", kitchen.activeKitchen.first())
            val preserved = kitchen.lots("home").first().single()
            assertEquals(BigDecimal("125.5"), preserved.quantity)
            assertEquals("0000000000001", preserved.code)
            assertEquals(LocalDate.of(2027, 1, 20), preserved.date)
            val extras = kitchen.extras("home").first()
            assertEquals("Tomate", extras.history.single().foodName)
            assertTrue(extras.shopping.isEmpty())
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun listAvoidsRepeatedGapsAndTransfersAPurchaseOnce() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, KitchenDatabase::class.java).build()
        try {
            val kitchen = KitchenRepository(db)
            kitchen.open(HOME_KITCHEN)
            val manual = ShoppingRow(HOME_KITCHEN, "manual", "Pasta", "pasta", "0.1", Measure.KG, false)
            kitchen.editShopping(null, manual)
            val needs = listOf(ShoppingGap("pasta", Measure.G, BigDecimal("160")))
            repeat(2) { kitchen.addGaps(HOME_KITCHEN, needs, mapOf("pasta" to "Pasta")) }
            val merged = kitchen.extras(HOME_KITCHEN).first().shopping.single()
            assertEquals(manual.id, merged.id)
            assertEquals("0,16", merged.amount?.display())
            kitchen.setBought(HOME_KITCHEN, merged.id, true)
            kitchen.addGaps(HOME_KITCHEN, needs, mapOf("pasta" to "Pasta"))
            val checked = kitchen.extras(HOME_KITCHEN).first().shopping.single()
            assertTrue(checked.checked)
            val input = LotInput("Pasta", "pasta", quantity = checked.amount, unit = checked.unit, shoppingId = checked.id)
            kitchen.save(HOME_KITCHEN, input)
            assertEquals("0,16", kitchen.lots(HOME_KITCHEN).first().single().quantity?.display())
            assertTrue(kitchen.extras(HOME_KITCHEN).first().shopping.isEmpty())
            try {
                kitchen.save(HOME_KITCHEN, input)
                fail("Se ingresó la misma compra dos veces.")
            } catch (_: StockChanged) {
                assertEquals(1, kitchen.lots(HOME_KITCHEN).first().size)
            }
            kitchen.open(DEMO_KITCHEN)
            assertTrue(kitchen.extras(DEMO_KITCHEN).first().shopping.none { it.id == manual.id })
        } finally {
            db.close()
        }
    }

    @Test fun cookingMarksOnlyTheMatchingMealAndRecordsAHistoryEntry() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, KitchenDatabase::class.java).build()
        try {
            val kitchen = KitchenRepository(db)
            kitchen.open(HOME_KITCHEN)
            val meal = MealKey(LocalDate.of(2026, 12, 6), MealSlot.LUNCH)
            kitchen.schedule(HOME_KITCHEN, PlannedMeal(meal, "pasta", 2))
            kitchen.setFavorite(HOME_KITCHEN, "pasta", true)
            try {
                kitchen.cook(HOME_KITCHEN, "wrong", "yogur", emptyList(), meal)
                fail("No se debe completar una receta cambiada.")
            } catch (_: StockChanged) {
                assertTrue(kitchen.extras(HOME_KITCHEN).first().history.isEmpty())
            }
            repeat(2) { kitchen.cook(HOME_KITCHEN, "meal", "pasta", emptyList(), meal) }
            val extras = kitchen.extras(HOME_KITCHEN).first()
            assertTrue(extras.meals.single().cooked)
            assertEquals(setOf("pasta"), extras.favorites)
            assertEquals("pasta", extras.history.single().recipeId)
        } finally {
            db.close()
        }
    }
}
