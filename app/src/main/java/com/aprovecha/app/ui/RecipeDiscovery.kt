package com.aprovecha.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.aprovecha.app.R
import com.aprovecha.app.domain.RecipeBook
import com.aprovecha.app.domain.RecipeCountry
import com.aprovecha.app.domain.normalize

@Composable
internal fun RegionalRecipePreview(book: RecipeBook, details: (String) -> Unit) {
    val highlights = remember(book) {
        listOf("lomo-saltado", "pao-de-queijo").mapNotNull { id -> book.recipes.firstOrNull { it.id == id } }
    }
    if (highlights.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Section("Sabores de Latinoamérica")
        val compact = LocalDensity.current.fontScale >= 1.35f
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            (if (compact) highlights.take(1) else highlights).forEach { recipe ->
                Surface(onClick = { details(recipe.id) }, modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer, shape = MaterialTheme.shapes.medium) {
                    Column {
                        RecipePhoto(recipe, Modifier.fillMaxWidth().heightIn(max = 155.dp).aspectRatio(1.48f))
                        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(recipe.name, style = MaterialTheme.typography.titleSmall)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(recipe.country?.label.orEmpty(), Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelMedium)
                                AppIcon(R.drawable.ic_arrow_right, Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RecipeCountryDialog(
    countries: Map<RecipeCountry, Int>,
    selected: RecipeCountry?,
    close: () -> Unit,
    select: (RecipeCountry?) -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    val query = normalize(search)
    val visible = RecipeCountry.entries.filter { it in countries && query in normalize(it.label) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("País o territorio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoodField("Buscar país o territorio", search, leading = R.drawable.ic_search) { search = it }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
                    if (query.isEmpty()) item {
                        CountryRow("Todas las recetas", selected == null, onClick = { select(null) })
                    }
                    items(visible, key = { it.name }) { country ->
                        CountryRow(country.label, selected == country, countries.getValue(country)) { select(country) }
                    }
                    if (visible.isEmpty()) item {
                        Text("No encontramos ese país.", Modifier.padding(vertical = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(close, Modifier.heightIn(min = 48.dp)) { Text("Cerrar") } },
    )
}

@Composable
private fun CountryRow(name: String, selected: Boolean, count: Int? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (count != null) Text(count.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (selected) AppIcon(R.drawable.ic_check, Modifier.size(18.dp), description = "Seleccionado")
    }
}
