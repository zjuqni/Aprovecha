package com.aprovecha.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aprovecha.app.data.LookupResult
import com.aprovecha.app.data.ProductSource
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BarcodeCoverageTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as AprovechaApplication

    @Test fun regionalIndexIdentifiesAnEcuadorianLabel() = runBlocking {
        val result = withTimeout(10_000) { app.catalog.lookup("7861021208010") }
        assertTrue(result.toString(), result is LookupResult.Found)
        val item = (result as LookupResult.Found).suggestion
        assertEquals(ProductSource.REGIONAL_INDEX, item.source)
        assertEquals("Hierba luisa", item.name)
    }

    @Test fun usdaAddsAnEcuadorianCodeMissingFromOpenFoodFacts() = runBlocking {
        val result = withTimeout(15_000) { app.catalog.lookup("7861000295451") }
        assertTrue(result.toString(), result is LookupResult.Found)
        val item = (result as LookupResult.Found).suggestion
        assertEquals(ProductSource.USDA_INDEX, item.source)
        assertEquals("CHIA SHOT", item.name)
        assertEquals("KUNACHIA", item.brand)
    }
}
