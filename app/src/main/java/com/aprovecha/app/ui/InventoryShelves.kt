package com.aprovecha.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aprovecha.app.domain.*
import java.time.LocalDate

private data class CabinetColors(val rim: Color, val highlight: Color, val interior: Color, val ink: Color)

private fun Place.cabinet(dark: Boolean): CabinetColors = when (this) {
    Place.FRIDGE -> if (dark) CabinetColors(Color(0xFF677D94), Color(0xFF34465D), Color(0xFF242D40), Color(0xFFE7EEF8))
        else CabinetColors(Color(0xFF8297AB), Color(0xFFCBDDED), Color(0xFFE4EDF5), Color(0xFF253D55))
    Place.PANTRY -> if (dark) CabinetColors(Color(0xFF8D6F49), Color(0xFF5D4228), Color(0xFF322415), Color(0xFFFFE8C8))
        else CabinetColors(Color(0xFFA47D53), Color(0xFFF3D9A5), Color(0xFFF8ECD1), Color(0xFF51351C))
    Place.FREEZER -> if (dark) CabinetColors(Color(0xFF8073A4), Color(0xFF443B5E), Color(0xFF2B273B), Color(0xFFF1EAFF))
        else CabinetColors(Color(0xFF9181AF), Color(0xFFDEDCF3), Color(0xFFF0EDF8), Color(0xFF463465))
}

internal fun List<Lot>.stockAmount(): String {
    val known = groupBy { it.unit }.mapNotNull { (unit, lots) ->
        lots.mapNotNull { it.quantity }.reduceOrNull { total, amount -> total + amount }
            ?.let { "${it.display()} ${unit.label}" }
    }
    return (known + listOfNotNull("Cantidad desconocida".takeIf { any { it.quantity == null } })).joinToString(" + ")
}

@Composable
internal fun InventoryShelves(place: Place, goods: List<List<Lot>>, groceries: List<Grocery>, today: LocalDate,
                              searching: Boolean, details: (Long) -> Unit) {
    val colors = place.cabinet(isSystemInDarkTheme())
    val shape = MaterialTheme.shapes.large
    val cavity = MaterialTheme.shapes.medium
    val lotCount = goods.sumOf { it.size }
    Column(Modifier.fillMaxWidth().clip(shape)
        .background(colors.highlight)
        .border(1.dp, colors.rim, shape).padding(8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppIcon(place.icon(), tint = colors.ink)
            Column(Modifier.weight(1f)) {
                Text(place.label, style = MaterialTheme.typography.headlineSmall, color = colors.ink)
                Text("$lotCount ${if (lotCount == 1) "lote" else "lotes"}", style = MaterialTheme.typography.labelMedium, color = colors.ink)
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().clip(cavity)
            .background(colors.interior)
            .border(1.dp, colors.rim, cavity).padding(horizontal = 9.dp, vertical = 10.dp)) {
            val readingWidth = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = when {
                readingWidth >= 540.dp -> 4
                readingWidth >= 400.dp -> 3
                readingWidth >= 235.dp -> 2
                else -> 1
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (goods.isEmpty()) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            when {
                                searching -> "No hay coincidencias en esta ubicación."
                                place == Place.FRIDGE -> "La nevera está vacía."
                                place == Place.PANTRY -> "La despensa está vacía."
                                else -> "El congelador está vacío."
                            },
                            style = MaterialTheme.typography.bodyMedium, color = colors.ink, textAlign = TextAlign.Center,
                        )
                    }
                    ShelfEdge(place, colors)
                }
                goods.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        row.forEach { group ->
                            StockTile(group, groceries, today, Modifier.weight(1f).fillMaxHeight(), details)
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                    ShelfEdge(place, colors)
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun ShelfEdge(place: Place, colors: CabinetColors) {
    if (place == Place.FREEZER) {
        Box(Modifier.fillMaxWidth().height(13.dp).clip(RoundedCornerShape(3.dp))
            .background(colors.highlight),
            contentAlignment = Alignment.Center) {
            Box(Modifier.width(44.dp).height(4.dp).clip(RoundedCornerShape(4.dp)).background(colors.ink.copy(alpha = .68f)))
        }
    } else {
        Column {
            HorizontalDivider(color = colors.rim)
            Box(Modifier.fillMaxWidth().height(4.dp).background(colors.highlight))
        }
    }
}

@Composable
private fun StockTile(group: List<Lot>, groceries: List<Grocery>, today: LocalDate,
                      modifier: Modifier, details: (Long) -> Unit) {
    val first = group.first()
    val nearest = group.minWith(lotOrder)
    val grocery = first.grocery(groceries)
    val status = nearest.status(today)
    val expired = status == DateStatus.EXPIRED
    val attention = status == DateStatus.REVIEW || nearest.priority(today)
    Card(onClick = { details(first.id) }, modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ProductPhoto(first.photo ?: grocery?.photo, grocery?.group, Modifier.fillMaxWidth().height(72.dp))
            Text(first.name, style = MaterialTheme.typography.titleSmall)
            val summary = group.stockAmount()
            Text(if (group.size == 1) "$summary · ${first.place.label}" else "$summary · ${group.size} lotes",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (expired || attention) {
                Status(if (nearest.soon && status == DateStatus.CURRENT) "Usar pronto" else status.label,
                    attention = attention, error = expired)
            }
        }
    }
}
