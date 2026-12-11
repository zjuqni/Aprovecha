package com.aprovecha.app.domain

import kotlinx.serialization.Serializable
import java.math.BigDecimal

enum class GroceryGroup(val label: String) {
    PRODUCE("Frutas y verduras"), DAIRY("Lácteos y huevos"), PROTEIN("Carnes y pescado"),
    STAPLES("Granos y secos"), CANS("Conservas y salsas"), BAKERY("Panadería"),
    DRINKS("Bebidas"), FROZEN("Congelados")
}

@Serializable
data class Grocery(
    val id: String,
    val name: String,
    val group: GroceryGroup,
    val place: Place,
    val unit: Measure,
    val ingredient: String? = null,
    val aliases: List<String> = emptyList(),
    val sizes: List<String> = emptyList(),
    val photo: String? = null,
) {
    fun matches(query: String): Boolean {
        val terms = normalize(query).split(Regex("\\s+"))
        val searchable = normalize((listOf(name, group.label) + aliases).joinToString(" "))
        return terms.all { it in searchable }
    }
}

@Serializable
data class PackageSize(val amount: String, val unit: Measure) {
    fun label() = "${checkNotNull(parseQuantity(amount)).display()} ${unit.label}"
}

private val packagedAmount = Regex(
    """^\s*(?:(\d{1,3})\s*[x×]\s*)?(\d+(?:[.,]\d+)?)\s*(kg|g|gr|ml|cl|l|litros?|oz|unidades?|ud\.?)(?=$|[^\p{L}])""",
    RegexOption.IGNORE_CASE,
)

fun packageSize(raw: String?): PackageSize? {
    val match = raw?.let(packagedAmount::find) ?: return null
    val count = match.groupValues[1].toBigDecimalOrNull() ?: BigDecimal.ONE
    val amount = parseQuantity(match.groupValues[2])?.multiply(count) ?: return null
    val (measure, value) = when (normalize(match.groupValues[3])) {
        "kg" -> Measure.KG to amount
        "g", "gr" -> Measure.G to amount
        "ml" -> Measure.ML to amount
        "cl" -> Measure.ML to amount.movePointRight(1)
        "l", "litro", "litros" -> Measure.L to amount
        "oz" -> Measure.G to amount.multiply(BigDecimal("28.349523125")).setScale(1, java.math.RoundingMode.HALF_UP)
        else -> Measure.UNIT to amount
    }
    return value.takeIf { it.signum() > 0 }?.let { PackageSize(it.stripTrailingZeros().toPlainString(), measure) }
}
