package com.aprovecha.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.aprovecha.app.R
import com.aprovecha.app.domain.RecipeCategory

@DrawableRes
internal fun RecipeCategory.icon() = when (this) {
    RecipeCategory.BREAKFAST -> R.drawable.ic_sunrise
    RecipeCategory.MAIN -> R.drawable.ic_cooking_pot
    RecipeCategory.SIDES -> R.drawable.ic_salad
    RecipeCategory.DESSERT -> R.drawable.ic_ice_cream_bowl
}

@Composable
internal fun AppIcon(
    @DrawableRes resource: Int,
    modifier: Modifier = Modifier,
    description: String? = null,
    tint: Color = LocalContentColor.current,
) {
    Icon(painter = painterResource(resource), contentDescription = description, modifier = modifier.size(24.dp), tint = tint)
}

@Composable
internal fun IllustratedEmpty(@DrawableRes artwork: Int, title: String, subtitle: String) {
    Surface(
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(artwork), null, Modifier.size(82.dp).clip(MaterialTheme.shapes.medium))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
