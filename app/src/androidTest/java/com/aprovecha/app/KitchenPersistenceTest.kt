package com.aprovecha.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aprovecha.app.data.*
import com.aprovecha.app.domain.Dimension
import com.aprovecha.app.domain.Measure
import com.aprovecha.app.domain.LabelType
import com.aprovecha.app.domain.Place
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class KitchenPersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val clock = Clock.fixed(Instant.parse("2026-12-06T18:00:00Z"), ZoneOffset.UTC)

    @Test fun productBarcodeSharesIdentityButRetainsIndependentLots() = runTest {
        Room.inMemoryDatabaseBuilder(context, KitchenDatabase::class.java).build().useDatabase { database ->
            val kitchen = KitchenRepository(database, clock)
            kitchen.open(HOME_KITCHEN)
            val food = LotInput("Yogur", "yogur", "0012345678905", BigDecimal("150"), date = LocalDate.now(clock))
            val first = kitchen.save(HOME_KITCHEN, food)
            val second = kitchen.save(HOME_KITCHEN, food.copy(date = food.date?.plusDays(5)))
            kitchen.open(DEMO_KITCHEN)
            assertNull(kitchen.knownProduct(DEMO_KITCHEN, checkNotNull(food.barcode)))
            kitchen.open(DEMO_KITCHEN, reset = true)
            assertTrue(kitchen.lots(DEMO_KITCHEN).first().none { it.id == first || it.id == second })
            val home = kitchen.lots(HOME_KITCHEN).first().sortedBy { it.id }
            assertEquals(listOf(first, second), home.map { it.id })
            assertEquals(1, home.map { it.productId }.distinct().size)
            assertEquals(listOf(food.date, food.date?.plusDays(5)), home.map { it.date })
        }
    }

    @Test fun paddedCodesUseTheProductAlreadyRegisteredInThatKitchen() = runTest {
        Room.inMemoryDatabaseBuilder(context, KitchenDatabase::class.java).build().useDatabase { database ->
            val kitchen = KitchenRepository(database, clock)
            kitchen.open(HOME_KITCHEN)
            val food = LotInput("Producto UPC", barcode = "0036000291452")
            kitchen.save(HOME_KITCHEN, food)
            val learned = kitchen.knownProduct(HOME_KITCHEN, "00036000291452")
            assertEquals(food.barcode, learned?.barcode)
            kitchen.save(HOME_KITCHEN, food.copy(barcode = "036000291452"))
            val lots = kitchen.lots(HOME_KITCHEN).first()
            assertEquals(2, lots.size)
            assertEquals(listOf(learned?.id), lots.map { it.productId }.distinct())
        }
    }

    @Test fun failedAndDuplicateConfirmationsAreAtomicEvenWhenConcurrent() = runTest {
        Room.inMemoryDatabaseBuilder(context, KitchenDatabase::class.java).build().useDatabase { database ->
            val kitchen = KitchenRepository(database, clock)
            kitchen.open(HOME_KITCHEN)
            val first = kitchen.save(HOME_KITCHEN, LotInput("Yogur", "yogur", quantity = BigDecimal("150")))
            val second = kitchen.save(HOME_KITCHEN, LotInput("Avena", "avena", quantity = BigDecimal("35")))
            val usage = Deduction(first, "yogur", BigDecimal("125"), Dimension.MASS)
            val overstock = Deduction(second, "avena", BigDecimal("36"), Dimension.MASS)
            try {
                kitchen.cook(HOME_KITCHEN, "cooking-failed", "yogur", listOf(usage, overstock))
                fail("La transacción debe rechazar el stock insuficiente.")
            } catch (_: StockChanged) {
                assertFalse(database.kitchenDao().confirmed(HOME_KITCHEN, "cooking-failed"))
                assertEquals(BigDecimal("150"), kitchen.lots(HOME_KITCHEN).first().find { it.id == first }?.quantity)
            }
            val requests = List(2) {
                async {
                    kitchen.cook(HOME_KITCHEN, "cooking-once", "yogur",
                        listOf(usage, overstock.copy(amountInBase = BigDecimal("25"))))
                }
            }
            requests.forEach { it.await() }
            val remaining = kitchen.lots(HOME_KITCHEN).first().associate { it.id to it.quantity }
            assertEquals(mapOf(first to BigDecimal("25"), second to BigDecimal("10")), remaining)
            assertTrue(database.kitchenDao().confirmed(HOME_KITCHEN, "cooking-once"))
        }
    }

    @Test fun relocatingALotKeepsTheQuantityAndDateAndRejectsAStaleLocation() = runTest {
        Room.inMemoryDatabaseBuilder(context, KitchenDatabase::class.java).build().useDatabase { database ->
            val kitchen = KitchenRepository(database, clock)
            kitchen.open(HOME_KITCHEN)
            val id = kitchen.save(HOME_KITCHEN, LotInput(
                "Pescado", quantity = BigDecimal("275.5"), date = LocalDate.now(clock).plusDays(2),
                label = LabelType.EXPIRY, soon = true,
            ))
            val original = kitchen.lots(HOME_KITCHEN).first().single()
            kitchen.relocate(HOME_KITCHEN, id, Place.FRIDGE, Place.FREEZER)
            kitchen.relocate(HOME_KITCHEN, id, Place.FRIDGE, Place.FREEZER)
            val stale = runCatching { kitchen.relocate(HOME_KITCHEN, id, Place.FRIDGE, Place.PANTRY) }
            assertTrue(stale.exceptionOrNull() is StockChanged)
            assertEquals(original.copy(place = Place.FREEZER), kitchen.lots(HOME_KITCHEN).first().single())
            assertTrue(kitchen.extras(HOME_KITCHEN).first().history.isEmpty())
        }
    }

    @Test fun fileReopenPreservesInventoryAndSelectedKitchen() = runTest {
        val file = "test-${UUID.randomUUID()}.db"
        fun openDatabase() = Room.databaseBuilder(context, KitchenDatabase::class.java, file).build()
        try {
            openDatabase().useDatabase {
                val kitchen = KitchenRepository(it, clock)
                kitchen.open(HOME_KITCHEN)
                kitchen.save(HOME_KITCHEN, LotInput("Leche", "leche", unit = Measure.ML, quantity = BigDecimal("123.45")))
            }
            openDatabase().useDatabase {
                val kitchen = KitchenRepository(it, clock)
                assertEquals(HOME_KITCHEN, kitchen.activeKitchen.first())
                assertEquals("Leche", kitchen.lots(HOME_KITCHEN).first().single().name)
                assertEquals(BigDecimal("123.45"), kitchen.lots(HOME_KITCHEN).first().single().quantity)
            }
        } finally {
            context.deleteDatabase(file)
        }
    }
}

private inline fun <T> KitchenDatabase.useDatabase(block: (KitchenDatabase) -> T): T = try {
    block(this)
} finally {
    close()
}
