package com.aprovecha.app.domain

data class PackagingFields(val names: List<String>, val sizes: List<PackageSize>)

private val printedAmount = Regex(
    """(?<![\p{L}\d])(?:\d{1,3}\s*[x×]\s*)?\d+(?:[.,]\d+)?\s*(?:kg|gr|g|ml|cl|litros?|l|oz|unidades?|ud\.?)(?!\p{L})""",
    RegexOption.IGNORE_CASE,
)
private val nutritionLine = Regex("""\b(?:porci[oó]n|raci[oó]n|valor(?:es)? nutricional(?:es)?|energia|calorias|kcal|sodio|carbohidratos|prote[ií]na)\b""",
    RegexOption.IGNORE_CASE)
private val netContent = Regex("""\b(?:peso neto|contenido neto|cont\.? neto|volumen neto|net wt|net weight|net content)\b""")
private val labelDetail = Regex(
    """\b(?:caducidad|expiracion|vencimiento|elaboracion|fabricacion|consumo preferente|registro sanitario|ingredientes|pvp|lote|hecho en|elaborado por)\b"""
)

fun packagingFields(lines: List<TextLine>, preferredName: (String) -> Boolean): PackagingFields {
    val ordered = lines.sortedWith(compareBy<TextLine> { it.top }.thenBy { it.left })
    val measurements = ordered.flatMapIndexed { index, line ->
        val normalized = normalize(line.text)
        if (nutritionLine.containsMatchIn(normalized)) return@flatMapIndexed emptyList()
        val explicit = netContent.containsMatchIn(normalized) ||
            ordered.getOrNull(index - 1)?.text?.let(::normalize)?.let(netContent::containsMatchIn) == true
        printedAmount.findAll(normalized).mapNotNull { match -> packageSize(match.value)?.let { explicit to it } }.toList()
    }
    val explicitSizes = measurements.filter { it.first }
    val sizes = explicitSizes.ifEmpty { measurements }.map { it.second }
        .distinctBy { it.unit.dimension to it.unit.base(checkNotNull(parseQuantity(it.amount))).stripTrailingZeros() }.take(6)
    val names = ordered.filter {
        val normalized = normalize(it.text)
        val letters = normalized.count(Char::isLetter)
        letters >= 3 && letters * 2 >= normalized.count { !it.isWhitespace() } && normalized.length <= 55 &&
            !netContent.containsMatchIn(normalized) && !labelDetail.containsMatchIn(normalized) &&
            !nutritionLine.containsMatchIn(normalized) && !printedAmount.containsMatchIn(normalized) &&
            !normalized.contains("www.") && !normalized.contains("@")
    }.sortedWith(compareByDescending<TextLine> { preferredName(it.text) }
        .thenByDescending { it.bottom - it.top }.thenBy { it.top })
        .map { it.text.trim() }.distinctBy(::normalize).take(6)
    return PackagingFields(names, sizes)
}
