package com.aprovecha.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aprovecha.app.R
import com.aprovecha.app.data.ProductSearch
import com.aprovecha.app.domain.GroceryGroup
import com.aprovecha.app.domain.normalize

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProductPicker(vm: KitchenViewModel, scannedCode: String, close: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf<GroceryGroup?>(null) }
    var requested by remember { mutableStateOf<String?>(null) }
    var inEcuador by rememberSaveable { mutableStateOf(true) }
    var requestNumber by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<ProductSearch?>(null) }
    var savedTab by rememberSaveable { mutableStateOf(false) }
    val showingSaved = savedTab && scannedCode.isBlank()
    val catalogScroll = rememberLazyListState()
    val savedScroll = rememberLazyListState()
    val term = query.trim()
    val savedMatches = if (showingSaved) {
        val products by vm.savedProducts.collectAsStateWithLifecycle(initialValue = emptyList())
        remember(products, term) {
            val words = normalize(term).split(Regex("\\s+")).filter(String::isNotEmpty)
            products.filter { product ->
                val searchable = normalize(listOfNotNull(product.name, product.barcode).joinToString(" "))
                words.all { it in searchable }
            }
        }
    } else emptyList()
    val matches = remember(vm.groceries, term, group) {
        vm.groceries.filter { (group == null || it.group == group) && it.matches(term) }
            .sortedWith(compareBy({ it.photo == null }, { normalize(it.name) }))
    }
    LaunchedEffect(requested, requestNumber, inEcuador) {
        result = requested?.let { vm.searchProducts(it, inEcuador) }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 680.dp).fillMaxSize(),
            state = if (showingSaved) savedScroll else catalogScroll,
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            item {
                Title("Elegir producto")
                if (scannedCode.isNotBlank()) {
                    Text("Vincular al código $scannedCode", style = MaterialTheme.typography.labelLarge)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Catálogo" to false, "Mis productos" to true).forEach { (label, personal) ->
                            FilterChip(showingSaved == personal, {
                                requested = null
                                result = null
                                savedTab = personal
                            }, label = { Text(label) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                val searchLabel = if (showingSaved) "Nombre o código guardado" else "Nombre, variedad o marca"
                FoodField(searchLabel, query, leading = R.drawable.ic_search) {
                    requested = null
                    result = null
                    query = it.take(80)
                }
                if (!showingSaved) {
                    Spacer(Modifier.height(10.dp))
                    Choice("Categoría", group, listOf(null) + GroceryGroup.entries, { it?.label ?: "Todas" }) { group = it }
                }
            }
            if (showingSaved) {
                if (savedMatches.isEmpty()) item {
                    Text(if (term.isBlank()) "Aquí aparecerán los productos que guardes en tu cocina."
                        else "Ningún producto guardado coincide con la búsqueda.")
                }
                items(savedMatches, key = { "saved:${it.id}" }) { product ->
                    val detail = listOfNotNull(product.barcode, product.packageSize?.label()).joinToString(" · ")
                    ProductPickerRow(product.name, detail, product.photo, null) {
                        vm.repeatProduct(product)
                        close()
                    }
                }
                return@LazyColumn
            }
            if (scannedCode.isBlank() && term.length >= 2) item {
                val searching = requested == term && result == null
                FilterChip(inEcuador, {
                    requested = null
                    result = null
                    inEcuador = !inEcuador
                }, label = { Text(if (inEcuador) "Mercado: Ecuador" else "Mercado: mundial") },
                    modifier = Modifier.heightIn(min = 48.dp))
                Spacer(Modifier.height(4.dp))
                FilledTonalButton(onClick = { result = null; requested = term; requestNumber++ },
                    enabled = !searching && result !is ProductSearch.Found, modifier = Modifier.heightIn(min = 48.dp)) {
                    AppIcon(R.drawable.ic_arrow_up_right, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (searching) "Buscando marcas…" else "Buscar marcas en línea")
                }
                when (val remote = result) {
                    null -> Unit
                    ProductSearch.Offline -> Text("Sin conexión. El catálogo local sigue disponible.")
                    ProductSearch.Unavailable -> Text("El catálogo en línea no respondió. Puedes elegir un alimento local.")
                    ProductSearch.Limited -> Text("El catálogo en línea está ocupado. Prueba más tarde.")
                    is ProductSearch.Found -> if (remote.products.isEmpty()) Text("No encontramos marcas con ese nombre.")
                        else Text("Marcas · Open Food Facts", style = MaterialTheme.typography.labelLarge)
                }
            }
            val remote = (result as? ProductSearch.Found)?.products.orEmpty()
            items(remote, key = { "off:${it.code}" }) { product ->
                ProductPickerRow(suggestedName(product).orEmpty(),
                    listOfNotNull(product.size?.label(), product.code).joinToString(" · "),
                    product.photo, null) {
                    vm.chooseCatalogProduct(product)
                    close()
                }
            }
            item {
                Text("${matches.size} ${if (matches.size == 1) "alimento" else "alimentos"} en el catálogo local",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 4.dp))
            }
            if (matches.isEmpty()) item {
                Text("Prueba con otro nombre o vuelve al formulario para escribirlo.")
            }
            items(matches, key = { it.id }) { product ->
                ProductPickerRow(product.name, "${product.group.label} · ${product.place.label}", product.photo, product.group) {
                    vm.chooseGrocery(product)
                    close()
                }
            }
        }
    }
}

@Composable
private fun ProductPickerRow(name: String, description: String, photo: String?, group: GroceryGroup?, select: () -> Unit) {
    Card(onClick = select, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.padding(9.dp), horizontalArrangement = Arrangement.spacedBy(13.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ProductPhoto(photo, group, Modifier.size(56.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AppIcon(R.drawable.ic_plus, modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}
