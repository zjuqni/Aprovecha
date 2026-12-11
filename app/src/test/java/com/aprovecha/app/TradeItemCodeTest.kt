package com.aprovecha.app

import com.aprovecha.app.domain.equivalentTradeCodes
import com.aprovecha.app.domain.gs1TradeCode
import com.aprovecha.app.domain.gtinKey
import org.junit.Assert.*
import org.junit.Test

class TradeItemCodeTest {
    @Test fun theSameUpcHasMatchingPaddedFormsButACaseHasItsOwnCode() {
        assertEquals("00036000291452", gtinKey("036000291452"))
        assertEquals(setOf("036000291452", "0036000291452", "00036000291452"),
            equivalentTradeCodes("036000291452").toSet())
        assertEquals(listOf("10036000291459"), equivalentTradeCodes("10036000291459"))
        assertNull(gtinKey("036000291453"))
        assertEquals(listOf("036000291453"), equivalentTradeCodes("036000291453"))
    }

    @Test fun readsOnlyExplicitAndValidGs1CodesFromTwoDimensionalOrTextLabels() {
        assertEquals("9504000059118", gs1TradeCode("]d2010950400005911817271231", false))
        assertEquals("9504000059118", gs1TradeCode("(01)09504000059118(17)271231", false))
        assertEquals("9504000059118", gs1TradeCode("https://id.example.org/01/09504000059118/10/A42?17=271231", false))
        assertEquals("9504000059118", gs1TradeCode("010950400005911817271231", true))
        assertNull(gs1TradeCode("https://example.org/products/09504000059118", false))
        assertNull(gs1TradeCode("https://id.example.org/01/09504000059119", false))
        assertNull(gs1TradeCode("010950400005911817271231", false))
    }
}
