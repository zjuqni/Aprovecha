package com.aprovecha.app

import com.aprovecha.app.domain.Measure
import com.aprovecha.app.domain.PackageSize
import com.aprovecha.app.domain.TextLine
import com.aprovecha.app.domain.packagingFields
import org.junit.Assert.assertEquals
import org.junit.Test

class PackagingTextTest {
    @Test fun distinguishesPackageContentFromNutritionAndPrices() {
        val lines = listOf(
            TextLine("MARCA", 1, 0, 60, 34),
            TextLine("Yogur griego", 1, 30, 48, 52),
            TextLine("30 g por porción", 0, 55, 80, 62),
            TextLine("Cont. neto 6 × 125 g", 0, 65, 80, 74),
            TextLine("PVP $2.24", 0, 75, 80, 85),
        )
        val fields = packagingFields(lines) { "yogur" in it.lowercase() }
        assertEquals(listOf("Yogur griego", "MARCA"), fields.names)
        assertEquals(listOf(PackageSize("750", Measure.G)), fields.sizes)
    }
}
