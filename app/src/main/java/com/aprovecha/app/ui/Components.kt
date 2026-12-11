package com.aprovecha.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aprovecha.app.R
import com.aprovecha.app.domain.*

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 680.dp).fillMaxWidth().fillMaxHeight()
                .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
fun Title(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
}

@Composable
fun Section(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

@Composable
fun Primary(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled) { Text(text) }
}

@Composable
fun Secondary(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled) { Text(text) }
}

@Composable
fun <T> Choice(title: String, value: T, options: List<T>, label: (T) -> String, pick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton({ open = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(label(value), Modifier.weight(1f))
                AppIcon(R.drawable.ic_chevron_down, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(open, { open = false }, Modifier.heightIn(max = 420.dp)) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(label(option)) }, onClick = {
                        open = false
                        pick(option)
                    })
                }
            }
        }
    }
}

@Composable
fun Status(text: String, attention: Boolean = false, error: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = when {
            error -> colors.errorContainer
            attention -> colors.tertiaryContainer
            else -> colors.primaryContainer
        },
        contentColor = when {
            error -> colors.onErrorContainer
            attention -> colors.onTertiaryContainer
            else -> colors.onPrimaryContainer
        },
        shape = MaterialTheme.shapes.small,
    ) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelLarge)
    }
}

fun Lot.amountText() = quantity?.let { "${it.display()} ${unit.label}" } ?: "Cantidad desconocida"

fun Lot.groupKey() = code?.let { "code:$it" } ?: "name:${normalize(name)}"

@Composable
fun LotStatus(lot: Lot, today: java.time.LocalDate) {
    val status = lot.status(today)
    val text = when {
        !lot.active -> "Agotado"
        lot.priority(today) && lot.soon && status != DateStatus.SOON -> "Usar pronto"
        else -> status.label
    }
    Status(text, status == DateStatus.SOON || status == DateStatus.REVIEW || lot.priority(today), status == DateStatus.EXPIRED)
}
