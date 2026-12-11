package com.aprovecha.app.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class AgendaGroup(val label: String) {
    TODAY("Fecha de hoy"),
    NEXT_DAYS("En 1 a 3 días"),
    THIS_WEEK("En 4 a 7 días"),
    MARKED("Marcados para usar pronto"),
    REVIEW("Por revisar"),
    LATER("En más de 7 días"),
    UNDATED("Sin fecha"),
}

enum class AgendaView(val label: String, val groups: List<AgendaGroup>) {
    SOON("Usar primero", listOf(AgendaGroup.TODAY, AgendaGroup.NEXT_DAYS, AgendaGroup.THIS_WEEK, AgendaGroup.MARKED)),
    REVIEW("Por revisar", listOf(AgendaGroup.REVIEW)),
    LATER("Otros lotes", listOf(AgendaGroup.LATER, AgendaGroup.UNDATED)),
}

class KitchenAgenda(lots: List<Lot>, val today: LocalDate) {
    private val byGroup = lots.filter(Lot::active).sortedWith(lotOrder).groupBy(::group)
    val urgent = this[AgendaGroup.TODAY] + this[AgendaGroup.NEXT_DAYS] + this[AgendaGroup.MARKED]
    val upcoming = urgent.size + this[AgendaGroup.THIS_WEEK].size
    val needsReview = this[AgendaGroup.REVIEW].size
    val dueForReminder = this[AgendaGroup.TODAY] + this[AgendaGroup.NEXT_DAYS]

    operator fun get(group: AgendaGroup): List<Lot> = byGroup[group].orEmpty()

    private fun group(lot: Lot): AgendaGroup {
        val date = lot.date
        return when {
            date == null -> if (lot.soon) AgendaGroup.MARKED else AgendaGroup.UNDATED
            date < today || lot.label == LabelType.UNKNOWN -> AgendaGroup.REVIEW
            date == today -> AgendaGroup.TODAY
            date <= today.plusDays(3) -> AgendaGroup.NEXT_DAYS
            date <= today.plusDays(7) -> AgendaGroup.THIS_WEEK
            lot.soon -> AgendaGroup.MARKED
            else -> AgendaGroup.LATER
        }
    }
}

fun Lot.agendaLabel(today: LocalDate): String {
    val printed = date ?: return if (soon) "Marcado para usar pronto" else "Sin fecha"
    val days = ChronoUnit.DAYS.between(today, printed)
    return when {
        days < 0 -> "${label.label} · ${printed.display()}"
        days == 0L -> "${label.label} · hoy"
        days == 1L -> "${label.label} · mañana"
        days <= 7 -> "${label.label} · en $days días"
        else -> "${label.label} · ${printed.display()}"
    }
}
