package com.aprovecha.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PhotoCredit(
    val id: String,
    val label: String,
    val name: String,
    val author: String,
    val source: String,
    val license: String,
    val licenseUrl: String,
    val assets: List<String>,
)

@Composable
internal fun MediaCredits() {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val credits = remember(context) {
        listOf("food_photos", "product_photos").flatMap { file ->
            context.assets.open("licenses/$file.json").bufferedReader().use {
                Json.decodeFromString<List<PhotoCredit>>(it.readText())
            }
        }
    }
    Page {
        Title("Fotos y licencias")
        Text("Las fotografías de Inicio, del recetario y del catálogo local son imágenes de referencia." +
            " Se recortaron y adaptaron a WebP. Cada foto conserva la licencia de su fuente.")
        TextButton({ links.openUri("https://github.com/lucide-icons/lucide/blob/2f44fd7ca3943a86f73de4416ab316c8261eb232/LICENSE") },
            Modifier.heightIn(min = 48.dp)) { Text("Licencia de los iconos Lucide") }
        TextButton({ links.openUri("https://github.com/undercasetype/Fraunces/blob/master/OFL.txt") },
            Modifier.heightIn(min = 48.dp)) { Text("Tipografía Fraunces · SIL Open Font License") }
        TextButton({ links.openUri("https://world.openfoodfacts.org/terms-of-use") },
            Modifier.heightIn(min = 48.dp)) { Text("Open Food Facts · datos y fotos de envases") }
        TextButton({ links.openUri("https://fdc.nal.usda.gov/download-datasets/") },
            Modifier.heightIn(min = 48.dp)) { Text("USDA FoodData Central · datos de productos") }
        credits.forEach { credit ->
            HorizontalDivider()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Section(credit.label)
                Text(credit.name, style = MaterialTheme.typography.bodyMedium)
                Text(credit.author, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowActions("Ver foto original" to { links.openUri(credit.source) },
                    credit.license to { links.openUri(credit.licenseUrl) })
            }
        }
    }
}
