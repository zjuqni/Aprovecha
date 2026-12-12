package com.aprovecha.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aprovecha.app.R
import com.aprovecha.app.domain.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun menuText(meals: List<PlannedMeal>, book: RecipeBook, today: LocalDate): String? {
    val recipes = book.recipes.associateBy { it.id }
    val days = meals.filter { it.key.date in today..today.plusDays(6) && it.recipeId in recipes }
        .groupBy { it.key.date }.toSortedMap()
    if (days.isEmpty()) return null
    val format = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es-EC"))
    return buildString {
        append("Menú semanal · Aprovecha")
        for ((date, menu) in days) {
            append("\n\n")
            append(date.format(format).replaceFirstChar { it.titlecase() })
            for (meal in menu.sortedBy { it.key.slot }) {
                append("\n• ${meal.key.slot.label} · ${recipes.getValue(meal.recipeId).name}")
                append(" (${servingsLabel(meal.servings)})")
            }
        }
    }
}

@Composable
internal fun ShareMenu(text: String) {
    val context = LocalContext.current
    OutlinedButton({
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, "Compartir menú"))
    }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        AppIcon(R.drawable.ic_share_2)
        Spacer(Modifier.width(8.dp))
        Text("Compartir menú")
    }
}
