package com.aprovecha.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aprovecha.app.R
import com.aprovecha.app.domain.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KitchenAgendaScreen(
    agenda: KitchenAgenda,
    firstView: AgendaView,
    groceries: List<Grocery>,
    reminders: (() -> Unit)?,
    details: (Long) -> Unit,
    recipes: (String) -> Unit,
    add: () -> Unit,
) {
    var view by rememberSaveable(firstView) { mutableStateOf(firstView) }
    val groups = view.groups.filter { agenda[it].isNotEmpty() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 680.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Title("Agenda de cocina") }
                    reminders?.let {
                        FilledTonalIconButton(it, modifier = Modifier.size(48.dp)) {
                            AppIcon(R.drawable.ic_bell, description = "Configurar recordatorios")
                        }
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AgendaView.entries.forEach { option ->
                        FilterChip(view == option, { view = option }, label = { Text(option.label) },
                            modifier = Modifier.heightIn(min = 48.dp))
                    }
                }
            }
            if (groups.isEmpty()) item {
                val (title, body) = when (view) {
                    AgendaView.SOON -> "Nada para usar primero" to "Aquí verás los lotes con fecha en los próximos siete días y los que marques para usar pronto."
                    AgendaView.REVIEW -> "Estás al día" to "Aquí aparecen las fechas que ya pasaron y las etiquetas cuyo tipo falta confirmar."
                    AgendaView.LATER -> "No hay otros lotes" to "Aquí aparecen los alimentos sin fecha y los que tienen una fecha más lejana."
                }
                IllustratedEmpty(R.drawable.art_cocina, title, body)
            }
            groups.forEach { group ->
                item(key = group.name) {
                    Section(group.label)
                }
                items(agenda[group], key = { it.id }) { lot ->
                    val grocery = lot.grocery(groceries)
                    AgendaLot(lot, grocery, agenda, view, details, recipes)
                }
            }
            if (groups.isEmpty() && view == AgendaView.SOON) item {
                Secondary("Añadir alimento", onClick = add)
            }
        }
    }
}

@Composable
private fun AgendaLot(lot: Lot, grocery: Grocery?, agenda: KitchenAgenda, view: AgendaView,
                      details: (Long) -> Unit, recipes: (String) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()) {
        Column {
            Surface(onClick = { details(lot.id) }, color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(11.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ProductPhoto(lot.photo ?: grocery?.photo, grocery?.group, Modifier.size(56.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(lot.name, style = MaterialTheme.typography.titleMedium)
                        Text("${lot.amountText()} · ${lot.place.label}", style = MaterialTheme.typography.bodySmall)
                        Text(lot.agendaLabel(agenda.today), style = MaterialTheme.typography.labelMedium,
                            color = if (view == AgendaView.REVIEW) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary)
                    }
                    AppIcon(R.drawable.ic_arrow_right, Modifier.size(18.dp))
                }
            }
            if (view == AgendaView.SOON && lot.ingredientId != null) {
                TextButton({ recipes(lot.ingredientId) }, modifier = Modifier.padding(start = 8.dp).heightIn(min = 48.dp)) {
                    AppIcon(R.drawable.ic_cooking_pot, Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Cocinar con ${lot.name}")
                }
            }
        }
    }
}
