package com.aprovecha.app.domain

import java.time.DateTimeException
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max

data class TextLine(
    val text: String,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val pass: Int = 0,
)

data class DateCandidate(
    val date: LocalDate,
    val type: LabelType,
    val source: String,
    val corrected: Boolean = false,
    val notation: String? = null,
) {
    fun needsConfirmation(today: LocalDate) = corrected || type == LabelType.UNKNOWN || notation != null || unusualYear(today)
    fun unusualYear(today: LocalDate) = date.year !in (today.year - 15)..(today.year + 15)
}

data class DateWithoutYear(
    val day: Int,
    val month: Int,
    val type: LabelType,
    val source: String,
    val notation: String,
) {
    fun withYear(year: Int): LocalDate? = try {
        LocalDate.of(year, month, day)
    } catch (_: DateTimeException) {
        null
    }
}

data class DateReading(
    val candidates: List<DateCandidate>,
    val fragments: List<String>,
    val excluded: List<String>,
    val missingYear: List<DateWithoutYear> = emptyList(),
)

private enum class Context(val label: LabelType?) {
    EXPIRY(LabelType.EXPIRY), BEST_BEFORE(LabelType.BEST_BEFORE), EXCLUDE(null), UNKNOWN(LabelType.UNKNOWN)
}

private val months = listOf(
    "enero ene january jan", "febrero feb february", "marzo mar march", "abril abr april apr",
    "mayo may", "junio jun june", "julio jul july", "agosto ago august aug",
    "septiembre setiembre september sept sep set", "octubre oct october", "noviembre nov november",
    "diciembre dic december dec",
).flatMapIndexed { index, names -> names.split(' ').map { it to index + 1 } }.toMap()
private val namedMonth = months.keys.sortedByDescending(String::length).joinToString("|")
private const val dayNumber = "[0-9oi]{1,2}"
private const val yearNumber = "[0-9oi]{4}|[0-9oi]{2}"
private const val wordGap = "[\\s.,/–-]*"
private const val numberSeparator = "\\s*([/.-])\\s*"
private val namedYmd = Regex("""(?<![a-z0-9])([0-9oi]{4})$wordGap($namedMonth)$wordGap($dayNumber)(?![0-9oi])""")
private val shortNamedYmd = Regex("""(?<![a-z0-9])([0-9oi]{4})$wordGap([a-z]{2})$wordGap($dayNumber)(?![0-9oi])""")
private val namedDmy = Regex("""(?<![a-z0-9])($dayNumber)$wordGap($namedMonth)$wordGap($yearNumber)(?![0-9oi])""")
private val namedMdy = Regex("""(?<![a-z0-9])($namedMonth)$wordGap($dayNumber)[\s.,/–-]+($yearNumber)(?![0-9oi])""")
private val numericYmd = Regex("""(?<![0-9oi])([0-9oi]{4})$numberSeparator($dayNumber)\2\s*($dayNumber)(?![0-9oi]|[/.-]\d)""")
private val numericShort = Regex("""(?<![0-9oi])(?<!\d[/.-])($dayNumber)$numberSeparator($dayNumber)\2\s*($yearNumber)(?![0-9oi]|[/.-]\d)""")
private val spacedYmd = Regex("""(?<!\d)(\d{4})\s+(\d{1,2})\s+(\d{1,2})(?!\d)""")
private val spacedShort = Regex("""(?<!\d)(\d{1,2})\s+(\d{1,2})\s+(\d{4}|\d{2})(?!\d)""")
private val compactNumeric = Regex("""(?<![a-z0-9])(\d{8}|\d{6})(?![a-z0-9])""")
private val separatedCue = Regex("""(?<![a-z0-9])(?:e\s+x\s+p|v\s+t\s+o|c\s+a\s+d)(?![a-z])""")
private val withoutYear = Regex("""(?<![0-9/.-])(\d{1,2})\s*[/–-]\s*(\d{1,2})(?![0-9]|\s*[/.-]\s*\d)""")
private val marker = Regex(
    """(?<![a-z])(?:cons(?:umo)?\.?\s*(?:pref(?:erente)?|preferencial)|best\s*before|b\.?b\.?(?:e|d)?|cad(?:ucidad|uca)?|venc?(?:imiento|e)?|vto|f(?:ec(?:ha)?)?\.?\s*v(?:to|enc(?:imiento|e)?)?\.?|exp(?:iraci[oó]n|iration|iry|ires)?|use\s*by|valid[eo]\s*hasta|fab(?:ricaci[oó]n)?|mfg|prod(?:ucci[oó]n)?|elab(?:oraci[oó]n)?|lot(?:e)?|batch)(?![a-z])"""
)
private data class Marker(val context: Context, val range: IntRange)
private data class ReadDate(val date: LocalDate, val corrected: Boolean, val notation: String? = null)
private data class MonthAndDay(val day: Int, val month: Int, val notation: String)
private data class DateToken(
    val range: IntRange, val possible: List<ReadDate>, val missingYear: List<MonthAndDay> = emptyList(),
)

private fun cues(line: String): List<Marker> = marker.findAll(line).map {
    val value = it.value
    val context = when {
        value.startsWith("fab") || value.startsWith("lot") || value.startsWith("elab") ||
            value == "mfg" || value.startsWith("prod") || value == "batch" -> Context.EXCLUDE
        value.startsWith("cons") || value.startsWith("best") || value.startsWith("b") -> Context.BEST_BEFORE
        else -> Context.EXPIRY
    }
    Marker(context, it.range)
}.toList()

private fun near(a: TextLine, b: TextLine): Boolean {
    if (a.bottom == a.top || b.bottom == b.top) return true
    val height = max(a.bottom - a.top, b.bottom - b.top)
    val verticalGap = max(a.top, b.top) - minOf(a.bottom, b.bottom)
    val horizontalGap = max(a.left, b.left) - minOf(a.right, b.right)
    return verticalGap <= height * 3 && horizontalGap <= height * 5 && abs(a.top - b.top) <= height * 4
}

private fun number(text: String) = text.replace('o', '0').replace('i', '1').toIntOrNull()

private fun buildDate(year: String, month: Int?, day: String, numericMonth: String = ""): ReadDate? {
    val yearValue = number(year) ?: return null
    val dayValue = number(day) ?: return null
    if (month == null || (year + day + numericMonth).count(Char::isDigit) < 3) return null
    val expanded = if (year.length == 2) yearValue + 2000 else yearValue
    if (expanded !in 1900..2199) return null
    return try {
        ReadDate(LocalDate.of(expanded, month, dayValue), (year + day + numericMonth).any { !it.isDigit() })
    } catch (_: DateTimeException) {
        null
    }
}

private fun dayMonthYear(first: String, second: String, year: String): List<ReadDate> {
    val dayFirst = buildDate(year, number(second), first, second)
    val monthFirst = buildDate(year, number(first), second, first)
    return if (dayFirst != null && monthFirst != null && dayFirst.date != monthFirst.date) {
        listOf(dayFirst.copy(notation = "Día/mes/año"), monthFirst.copy(notation = "Mes/día/año"))
    } else listOfNotNull(dayFirst ?: monthFirst)
}

private fun tokens(text: String, markers: List<Marker>): List<DateToken> = buildList<DateToken> {
    fun collect(regex: Regex, marked: Boolean = false, decode: (List<String>) -> List<ReadDate>) {
        regex.findAll(text).forEach { match ->
            val cue = markers.lastOrNull { it.range.last < match.range.first }
            val explicit = cue != null && cue.context != Context.EXCLUDE &&
                text.substring(cue.range.last + 1, match.range.first).all { it.isWhitespace() || it in ".,:-" }
            if ((!marked || explicit) && none { it.range.first <= match.range.last && it.range.last >= match.range.first }) {
                add(DateToken(match.range, decode(match.groupValues)))
            }
        }
    }
    collect(namedYmd) { listOfNotNull(buildDate(it[1], months[it[2]], it[3])) }
    collect(namedDmy) { listOfNotNull(buildDate(it[3], months[it[2]], it[1])) }
    collect(namedMdy) { listOfNotNull(buildDate(it[3], months[it[1]], it[2])) }
    collect(shortNamedYmd, marked = true) { match ->
        val prefix = match[2]
        months.filterKeys { it.startsWith(prefix) }.values.distinct().mapNotNull {
            buildDate(match[1], it, match[3])?.copy(corrected = true, notation = "Mes parcialmente leído")
        }
    }
    collect(numericYmd) { listOfNotNull(buildDate(it[1], number(it[3]), it[4], it[3])) }
    collect(numericShort) { dayMonthYear(it[1], it[3], it[4]) }
    collect(spacedYmd, marked = true) { listOfNotNull(buildDate(it[1], number(it[2]), it[3], it[2])) }
    collect(spacedShort, marked = true) { dayMonthYear(it[1], it[2], it[3]) }
    collect(compactNumeric, marked = true) { groups ->
        val code = groups[1]
        val dmy = dayMonthYear(code.take(2), code.substring(2, 4), code.drop(4))
        val ymd = buildDate(code.dropLast(4), number(code.takeLast(4).take(2)), code.takeLast(2))
        if (ymd != null && dmy.isNotEmpty() && dmy.none { it.date == ymd.date }) {
            dmy.map { it.copy(notation = it.notation ?: "Día/mes/año") } + ymd.copy(notation = "Año/mes/día")
        } else (dmy + listOfNotNull(ymd)).distinctBy(ReadDate::date)
    }
    withoutYear.findAll(text).filter { candidate ->
        none { it.range.first <= candidate.range.last && it.range.last >= candidate.range.first }
    }.forEach { match ->
        val first = match.groupValues[1].toInt()
        val second = match.groupValues[2].toInt()
        val options = listOf(
            MonthAndDay(first, second, "Día/mes"), MonthAndDay(second, first, "Mes/día"),
        ).distinctBy { it.day to it.month }.filter {
            buildDate("2000", it.month, it.day.toString()) != null
        }
        if (options.isNotEmpty()) add(DateToken(match.range, emptyList(), options))
    }
}.sortedBy { it.range.first }

fun parsePrintedDates(lines: List<TextLine>, today: LocalDate = LocalDate.now()): DateReading {
    val observed = lines.groupBy(TextLine::pass).values.map(::parseDatePass)
    val dates = observed.flatMap(DateReading::candidates)
    val clearMonthDays = dates.filter { !it.corrected && it.type != LabelType.UNKNOWN }
        .mapTo(hashSetOf()) { it.date.monthValue to it.date.dayOfMonth }
    val ranked = dates.sortedWith(compareBy<DateCandidate> { it.unusualYear(today) }
        .thenBy { it.type == LabelType.UNKNOWN }.thenBy { it.corrected }
        .thenByDescending { it.corrected && (it.date.monthValue to it.date.dayOfMonth) in clearMonthDays })
    val knownDates = ranked.filter { it.type != LabelType.UNKNOWN && !it.corrected }.mapTo(hashSetOf()) { it.date }
    return DateReading(
        ranked.filterNot { it.type == LabelType.UNKNOWN && it.date in knownDates }.distinctBy { it.date to it.type },
        lines.map(TextLine::text).filter(String::isNotBlank).distinct(),
        observed.flatMap(DateReading::excluded).distinct(),
        observed.flatMap(DateReading::missingYear).distinctBy { Triple(it.day, it.month, it.type) },
    )
}

private fun parseDatePass(lines: List<TextLine>): DateReading {
    val ordered = joinLabelFragments(lines).sortedWith(compareBy<TextLine> { it.top }.thenBy { it.left })
    val observed = ordered.map { line ->
        val cueRepaired = separatedCue.replace(normalize(line.text)) { it.value.filterNot(Char::isWhitespace) }
        val normalized = marker.replace(cueRepaired) { "${it.value} " }
        val markers = cues(normalized)
        tokens(normalized, markers) to markers
    }
    val excluded = linkedSetOf<String>()
    val incomplete = mutableListOf<DateWithoutYear>()
    val found = buildList {
        ordered.forEachIndexed { index, line ->
            val (dates, markers) = observed[index]
            if (markers.any { it.context == Context.EXCLUDE } && dates.isEmpty()) excluded += line.text
            dates.forEachIndexed dateMatch@{ matchIndex, token ->
                val previous = dates.getOrNull(matchIndex - 1)?.range?.last ?: -1
                val prefix = markers.lastOrNull { it.range.first > previous && it.range.last < token.range.first }
                val suffix = markers.firstOrNull { it.range.first > token.range.last && matchIndex == dates.lastIndex }
                val markerForDate = prefix ?: suffix ?: markers.lastOrNull { it.range.last < token.range.first }
                val neighbor = if (markerForDate == null) {
                    listOf(index - 1, index + 1).firstOrNull { i ->
                        i in ordered.indices && near(line, ordered[i]) && observed[i].first.isEmpty() &&
                            observed[i].second.map { it.context }.distinct().size == 1
                    }
                } else null
                val context = markerForDate?.context ?: neighbor?.let { observed[it].second.first().context } ?: Context.UNKNOWN
                val source = neighbor?.let { "${ordered[it].text} / ${line.text}" } ?: line.text
                if (context == Context.EXCLUDE) {
                    excluded += source
                    return@dateMatch
                }
                if (context == Context.EXPIRY || context == Context.BEST_BEFORE) {
                    token.missingYear.forEach { value ->
                        incomplete += DateWithoutYear(value.day, value.month, checkNotNull(context.label), source, value.notation)
                    }
                }
                token.possible.forEach { date ->
                    add(DateCandidate(date.date, checkNotNull(context.label), source, date.corrected, date.notation))
                }
            }
        }
    }
    return DateReading(found, emptyList(), excluded.toList(), incomplete)
}

private fun joinLabelFragments(lines: List<TextLine>): List<TextLine> {
    val valid = lines.filter { it.right > it.left && it.bottom > it.top }.sortedBy(TextLine::left)
    val remaining = valid.toMutableList()
    val rows = buildList {
        while (remaining.isNotEmpty()) {
            var row = remaining.removeAt(0)
            while (true) {
                val match = remaining.indexOfFirst { fragment ->
                    val h = minOf(row.bottom - row.top, fragment.bottom - fragment.top)
                    val overlap = minOf(row.bottom, fragment.bottom) - max(row.top, fragment.top)
                    fragment.left >= row.right - h / 4 && fragment.left <= row.right + h &&
                        overlap * 2 >= h
                }
                if (match == -1) break
                val fragment = remaining.removeAt(match)
                row = row.copy(text = "${row.text} ${fragment.text}", right = maxOf(row.right, fragment.right),
                    top = minOf(row.top, fragment.top), bottom = maxOf(row.bottom, fragment.bottom))
            }
            add(row)
        }
    }
    return lines.filterNot { it in valid } + rows
}

fun barcodeText(input: String, compressedUpc: Boolean = false): String? {
    val code = input.trim()
    if (code.length !in setOf(8, 12, 13, 14) || code.any { it !in '0'..'9' }) return null
    if (compressedUpc) {
        if (code.length != 8 || code.first() !in '0'..'1') return null
        val suffix = code[6]
        val body = when (suffix) {
            '0', '1', '2' -> "${code.substring(1, 3)}${suffix}0000${code.substring(3, 6)}"
            '3' -> "${code.substring(1, 4)}00000${code.substring(4, 6)}"
            '4' -> "${code.substring(1, 5)}00000${code[5]}"
            else -> "${code.substring(1, 6)}0000$suffix"
        }
        return "0${code.first()}$body${code.last()}"
    }
    return if (code.length == 12) "0$code" else code
}
