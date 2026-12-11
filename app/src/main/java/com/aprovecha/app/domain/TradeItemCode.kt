package com.aprovecha.app.domain

import java.net.URI

/** Verifies the check digit before comparing two representations of the same GS1 trade item. */
fun gtinKey(raw: String): String? {
    val code = raw.trim()
    if (code.length !in setOf(8, 12, 13, 14) || code.any { it !in '0'..'9' } || code.all { it == '0' }) return null
    val weighted = code.dropLast(1).reversed().mapIndexed { index, digit ->
        digit.digitToInt() * if (index % 2 == 0) 3 else 1
    }.sum()
    if ((10 - weighted % 10) % 10 != code.last().digitToInt()) return null
    return code.padStart(14, '0')
}

fun equivalentTradeCodes(code: String): List<String> {
    val key = gtinKey(code) ?: return listOf(code)
    return (listOf(code) + listOf(8, 12, 13, 14).map { key.takeLast(it) }.filter { gtinKey(it) == key }).distinct()
}

private val parenthesizedGtin = Regex("""\(01\)([0-9]{14})(?![0-9])""")
private val initialGtin = Regex("""^01([0-9]{14})(?=$|[0-9\u001D])""")

/** Reads an explicit GS1 product identifier from retail 2D symbols or GS1-128. */
fun gs1TradeCode(raw: String, allowUnmarkedElements: Boolean): String? {
    val value = raw.trim(' ', '\r', '\n', '\t')
    val identifier = value.take(3)
    val withGs1Prefix = identifier in setOf("]d2", "]C1", "]Q3")
    val fromElements = value.trimStart('\u001d')
    val code = when {
        value.startsWith("https://") || value.startsWith("http://") -> {
            val uri = try {
                URI(value)
            } catch (_: java.net.URISyntaxException) {
                return null
            }
            if (uri.host.isNullOrEmpty()) return null
            val segments = uri.rawPath.orEmpty().split('/').filter(String::isNotEmpty)
            segments.zipWithNext().firstOrNull { (ai, gtin) -> ai == "01" && gtin.length == 14 }?.second
        }
        value.startsWith("(") -> parenthesizedGtin.find(value)?.groupValues?.get(1)
        withGs1Prefix -> initialGtin.find(value.drop(3).trimStart('\u001d'))?.groupValues?.get(1)
        allowUnmarkedElements || value != fromElements -> initialGtin.find(fromElements)?.groupValues?.get(1)
        else -> null
    } ?: return null
    val key = gtinKey(code) ?: return null
    // Retain existing storage conventions for plain UPC-A and EAN scans.
    return equivalentTradeCodes(key).firstOrNull { it.length == 8 }
        ?: key.takeLast(13).takeIf { gtinKey(it) == key }
        ?: key
}
