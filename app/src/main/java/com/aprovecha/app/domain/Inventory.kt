package com.aprovecha.app.domain

import java.math.BigDecimal
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Place(val label: String) {
    FRIDGE("Nevera"), PANTRY("Despensa"), FREEZER("Congelador")
}

enum class Dimension { MASS, VOLUME, COUNT }

enum class Measure(val label: String, val dimension: Dimension, private val shift: Int = 0) {
    G("g", Dimension.MASS), KG("kg", Dimension.MASS, 3),
    ML("ml", Dimension.VOLUME), L("l", Dimension.VOLUME, 3),
    UNIT("ud.", Dimension.COUNT);

    fun base(value: BigDecimal): BigDecimal = value.movePointRight(shift)
    fun fromBase(value: BigDecimal): BigDecimal = value.movePointLeft(shift)
}

enum class LabelType(val label: String) {
    EXPIRY("Caducidad"), BEST_BEFORE("Consumo preferente"), UNKNOWN("Tipo sin identificar")
}

enum class DateStatus(val label: String) {
    NONE("Sin fecha"), CURRENT("Fecha vigente"), SOON("Próximo"),
    EXPIRED("Fecha de caducidad pasada"), REVIEW("Por revisar"), UNIDENTIFIED("Tipo sin identificar")
}

data class Lot(
    val id: Long,
    val productId: Long,
    val name: String,
    val ingredientId: String?,
    val code: String?,
    val quantity: BigDecimal?,
    val unit: Measure,
    val place: Place,
    val date: LocalDate?,
    val label: LabelType,
    val soon: Boolean,
    val addedAt: Long,
    val photo: String? = null,
    val packageSize: PackageSize? = null,
) {
    val active get() = quantity?.signum() != 0

    fun status(today: LocalDate): DateStatus = when {
        date == null -> DateStatus.NONE
        date.isBefore(today) && label == LabelType.EXPIRY -> DateStatus.EXPIRED
        date.isBefore(today) -> DateStatus.REVIEW
        label == LabelType.UNKNOWN -> DateStatus.UNIDENTIFIED
        date <= today.plusDays(3) -> DateStatus.SOON
        else -> DateStatus.CURRENT
    }

    fun eligible(today: LocalDate) = active && (date == null || date >= today)

    fun priority(today: LocalDate) = eligible(today) && (soon || status(today) == DateStatus.SOON)
}

val lotOrder: Comparator<Lot> = compareBy<Lot> { it.date == null }.thenBy { it.date }
    .thenBy { it.addedAt }.thenBy { it.id }

fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).trim()

fun parseQuantity(text: String): BigDecimal? = text.trim()
    .takeIf { it.length <= 24 && it.matches(Regex("[0-9]+(?:[.,][0-9]+)?")) }
    ?.replace(',', '.')?.toBigDecimalOrNull()

fun BigDecimal.display(): String = stripTrailingZeros().toPlainString().replace('.', ',')

private val spanishDate = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' uuuu", Locale.forLanguageTag("es"))
private val manualDate = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT)

fun LocalDate.display(): String = format(spanishDate)
fun LocalDate.formText(): String = format(manualDate)
fun readManualDate(text: String): LocalDate? = try {
    LocalDate.parse(text.trim(), manualDate).takeIf { it.year in 1..9999 }
} catch (_: java.time.DateTimeException) {
    null
}
