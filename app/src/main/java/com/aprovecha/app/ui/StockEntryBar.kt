package com.aprovecha.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aprovecha.app.R

@Composable
internal fun StockEntryBar(enabled: Boolean, hasTabs: Boolean, manual: () -> Unit, scan: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.windowInsetsPadding(
                if (hasTabs) WindowInsets(0, 0, 0, 0)
                else WindowInsets.navigationBars.only(WindowInsetsSides.Bottom),
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HorizontalDivider(color = colors.outlineVariant)
            Row(
                Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(manual, Modifier.weight(1f).heightIn(min = 48.dp).fillMaxHeight(), enabled,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, if (enabled) colors.outline else colors.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
                    AppIcon(R.drawable.ic_plus, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Añadir a mano", textAlign = TextAlign.Center)
                }
                Button(scan, Modifier.weight(1f).heightIn(min = 48.dp).fillMaxHeight(), enabled,
                    shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
                    AppIcon(R.drawable.ic_scan_barcode, Modifier.size(20.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Escanear", textAlign = TextAlign.Center)
                }
            }
        }
    }
}
