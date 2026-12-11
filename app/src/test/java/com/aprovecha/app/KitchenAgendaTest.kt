package com.aprovecha.app

import com.aprovecha.app.domain.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class KitchenAgendaTest {
    private val today = LocalDate.of(2026, 12, 6)

    @Test fun separatesDatesThatNeedReviewFromDatedAndManuallyMarkedStock() {
        val kitchen = KitchenAgenda(listOf(
            lot(1, 7), lot(2, 3), lot(3, 0), lot(4, 1, LabelType.UNKNOWN),
            lot(5, -1, LabelType.BEST_BEFORE, marked = true), lot(6, null, marked = true),
            lot(7, null), lot(8, 8), lot(9, 0, finished = true), lot(10, 1, LabelType.BEST_BEFORE),
        ), today)

        assertEquals(listOf(3L, 10L, 2L, 6L), kitchen.urgent.map { it.id })
        assertEquals(listOf(3L, 10L, 2L), kitchen.dueForReminder.map { it.id })
        assertEquals(listOf(5L, 4L), kitchen[AgendaGroup.REVIEW].map { it.id })
        assertEquals(listOf(1L), kitchen[AgendaGroup.THIS_WEEK].map { it.id })
        assertEquals(listOf(7L), kitchen[AgendaGroup.UNDATED].map { it.id })
        assertEquals(listOf(8L), kitchen[AgendaGroup.LATER].map { it.id })
        assertEquals(5, kitchen.upcoming)
    }

    private fun lot(id: Long, days: Long?, label: LabelType = LabelType.EXPIRY,
                    marked: Boolean = false, finished: Boolean = false): Lot {
        val amount = if (finished) "0" else "125"
        return Lot(id, id, "Alimento $id", null, null, amount.toBigDecimal(), Measure.G, Place.FRIDGE,
            days?.let(today::plusDays), label, marked, id)
    }
}
