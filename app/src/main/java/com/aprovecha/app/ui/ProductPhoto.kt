package com.aprovecha.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.graphics.scale
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.aprovecha.app.R
import com.aprovecha.app.camera.decodeSelectedImage
import com.aprovecha.app.domain.Grocery
import com.aprovecha.app.domain.GroceryGroup
import com.aprovecha.app.domain.Lot
import com.aprovecha.app.domain.normalize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

internal fun Lot.grocery(groceries: List<Grocery>): Grocery? {
    val name = normalize(name.substringBefore(" · "))
    return groceries.firstOrNull { item -> name == normalize(item.name) || item.aliases.any { normalize(it) == name } }
        ?: groceries.firstOrNull { ingredientId != null && it.ingredient == ingredientId }
}

internal fun GroceryGroup?.icon() = when (this) {
    GroceryGroup.PRODUCE -> R.drawable.ic_salad
    GroceryGroup.DAIRY -> R.drawable.ic_egg
    GroceryGroup.PROTEIN -> R.drawable.ic_fish
    GroceryGroup.STAPLES -> R.drawable.ic_wheat
    GroceryGroup.CANS -> R.drawable.ic_package_open
    GroceryGroup.BAKERY -> R.drawable.ic_sandwich
    GroceryGroup.DRINKS -> R.drawable.ic_milk
    GroceryGroup.FROZEN -> R.drawable.ic_snowflake
    null -> R.drawable.ic_shopping_basket
}

@Composable
internal fun ProductPhoto(photo: String?, group: GroceryGroup?, modifier: Modifier = Modifier) {
    val shape = MaterialTheme.shapes.medium
    Surface(modifier, shape = shape, color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            AppIcon(group.icon(), modifier = Modifier.size(26.dp))
            if (photo != null) {
                val source = if (photo.startsWith("products/")) "file:///android_asset/$photo" else photo
                AsyncImage(source, contentDescription = null, modifier = Modifier.fillMaxSize().clip(shape),
                    contentScale = ContentScale.Crop)
            }
        }
    }
}

internal suspend fun storeProductPhoto(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    val folder = File(context.filesDir, "product-photos").apply { mkdirs() }
    val file = File(folder, "${UUID.randomUUID()}.jpg")
    try {
        val raw = decodeSelectedImage(context, uri) ?: return@withContext null
        val edge = maxOf(raw.width, raw.height)
        try {
            val scaled = if (edge <= 640) raw else {
                raw.scale((raw.width * 640 / edge).coerceAtLeast(1),
                    (raw.height * 640 / edge).coerceAtLeast(1))
            }
            try {
                if (!file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }) {
                    throw IOException("No se pudo guardar la foto.")
                }
            } finally {
                if (scaled !== raw) scaled.recycle()
            }
        } finally {
            raw.recycle()
        }
        Uri.fromFile(file).toString()
    } catch (_: IOException) {
        file.delete()
        null
    } catch (_: IllegalArgumentException) {
        file.delete()
        null
    } catch (_: SecurityException) {
        file.delete()
        null
    }
}
