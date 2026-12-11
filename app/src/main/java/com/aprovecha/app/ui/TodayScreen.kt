package com.aprovecha.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.aprovecha.app.R
import com.aprovecha.app.domain.*
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HomeLocale = Locale.forLanguageTag("es-EC")
private val HomeDate = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", HomeLocale)

@Composable
internal fun TodayScreen(
    state: InventoryState,
    matches: List<RecipeMatch>,
    book: RecipeBook,
    groceries: List<Grocery>,
    agenda: KitchenAgenda,
    openAgenda: (AgendaView) -> Unit,
    openLot: (Long) -> Unit,
    details: (String) -> Unit,
    catalog: () -> Unit,
    shop: () -> Unit,
    openMeal: (PlannedMeal) -> Unit,
) {
    val hasFood = state.lots.any(Lot::active)
    val recommendation = matches.firstOrNull { it.coverage == Coverage.COMPLETE }
        ?: matches.firstOrNull { it.coverage == Coverage.CLOSE }
    val plannedToday = state.extras.meals.filter { it.key.date == state.today }.sortedBy { it.key.slot.ordinal }
    val pending = state.extras.shopping.count { !it.checked }

    Page {
        MarketHeading("Hoy en casa", state.today.format(HomeDate).replaceFirstChar { it.titlecase(HomeLocale) })

        if (hasFood) {
            HomeAgenda(agenda, groceries, openAgenda, openLot)
        } else {
            FirstFood()
        }

        if (hasFood && recommendation != null) {
            RecipeOnHand(recommendation, book) { details(recommendation.recipe.id) }
        } else {
            HorizontalDivider()
            HomeLink("Ver recetario", "Busca ideas por ingrediente", R.drawable.ic_book_open, onClick = catalog)
        }

        if (plannedToday.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Section("En el plan de hoy")
                plannedToday.forEach { meal ->
                    val recipe = book.recipes.firstOrNull { it.id == meal.recipeId }
                    if (recipe != null) {
                        HomeLink(recipe.name, listOfNotNull(meal.key.slot.label, "Preparado".takeIf { meal.cooked })
                            .joinToString(" · "), R.drawable.ic_calendar_days) { openMeal(meal) }
                    }
                }
            }
        }

        if (pending > 0) {
            HorizontalDivider()
            HomeLink("Lista de compra", if (pending == 1) "1 alimento pendiente" else "$pending alimentos pendientes",
                R.drawable.ic_shopping_basket, onClick = shop)
        }
    }
}

@Composable
private fun HomeAgenda(
    agenda: KitchenAgenda,
    groceries: List<Grocery>,
    openAgenda: (AgendaView) -> Unit,
    openLot: (Long) -> Unit,
) {
    val upcoming = (agenda.urgent + agenda[AgendaGroup.THIS_WEEK]).take(2)
    val colors = MaterialTheme.colorScheme
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button) { openAgenda(AgendaView.SOON) },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Usar primero", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            if (agenda.upcoming > 0) {
                Text(if (agenda.upcoming == 1) "1 lote" else "${agenda.upcoming} lotes",
                    style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            }
            AppIcon(R.drawable.ic_arrow_right, Modifier.size(20.dp), tint = colors.primary)
        }

        if (upcoming.isEmpty()) {
            Text("No tienes fechas próximas.", Modifier.padding(bottom = 6.dp),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        } else {
            Surface(
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    upcoming.forEachIndexed { index, lot ->
                        if (index > 0) ReceiptRule(colors.outline)
                        val grocery = lot.grocery(groceries)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button) { openLot(lot.id) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ProductPhoto(lot.photo ?: grocery?.photo, grocery?.group, Modifier.size(45.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(lot.name, style = MaterialTheme.typography.titleMedium)
                                Text(lot.agendaLabel(agenda.today).replace(" · ", ", "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (lot.date == agenda.today) colors.tertiary else colors.onSurfaceVariant)
                            }
                            AppIcon(R.drawable.ic_chevron_right, Modifier.size(17.dp), tint = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        if (agenda.needsReview > 0) {
            Spacer(Modifier.height(7.dp))
            val subtitle = agenda[AgendaGroup.REVIEW].singleOrNull()?.name ?: "${agenda.needsReview} lotes"
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                    .background(colors.tertiaryContainer).clickable(role = Role.Button) { openAgenda(AgendaView.REVIEW) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val ink = colors.onTertiaryContainer
                AppIcon(R.drawable.ic_info, Modifier.size(18.dp), tint = ink)
                Column(Modifier.weight(1f)) {
                    Text("Por revisar", style = MaterialTheme.typography.titleSmall, color = ink)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ink)
                }
                AppIcon(R.drawable.ic_chevron_right, Modifier.size(17.dp), tint = ink)
            }
        }
    }
}

@Composable
private fun ReceiptRule(color: Color) {
    Canvas(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(1.dp)) {
        drawLine(color, Offset.Zero, Offset(size.width, 0f), strokeWidth = size.height,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
    }
}

@Composable
private fun FirstFood() {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Section("Tu cocina está vacía")
        Text("Añade lo que tienes en casa. Aquí verás qué usar primero.",
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun RecipeOnHand(match: RecipeMatch, book: RecipeBook, open: () -> Unit) {
    val recipe = match.recipe
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(if (match.coverage == Coverage.COMPLETE) "Con lo que tienes" else "Te falta poco",
            style = MaterialTheme.typography.headlineSmall)
        Surface(
            onClick = open, modifier = Modifier.fillMaxWidth(), color = colors.secondaryContainer,
            contentColor = colors.onSecondaryContainer, shape = MaterialTheme.shapes.medium,
        ) {
            BoxWithConstraints(Modifier.padding(12.dp)) {
                val inline = maxWidth >= 288.dp && LocalDensity.current.fontScale <= 1.2f
                if (inline) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        RecipePhoto(recipe, Modifier.size(width = 100.dp, height = 120.dp).clip(MaterialTheme.shapes.small))
                        RecipePreviewText(match, book, Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        RecipePhoto(recipe, Modifier.fillMaxWidth().height(118.dp).clip(MaterialTheme.shapes.medium))
                        RecipePreviewText(match, book)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipePreviewText(match: RecipeMatch, book: RecipeBook, modifier: Modifier = Modifier) {
    val recipe = match.recipe
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${recipe.minutes} min · ${servingsLabel(recipe.servings)}",
            style = MaterialTheme.typography.labelMedium, color = colors.onSecondaryContainer)
        Text(recipe.name, style = MaterialTheme.typography.headlineSmall)
        Text(match.reason(book), style = MaterialTheme.typography.bodyMedium, color = colors.onSecondaryContainer)
        Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Ver receta", style = MaterialTheme.typography.labelLarge, color = colors.onSecondaryContainer)
            AppIcon(R.drawable.ic_arrow_right, Modifier.size(16.dp), tint = colors.onSecondaryContainer)
        }
    }
}

@Composable
private fun HomeLink(
    title: String,
    subtitle: String,
    @DrawableRes icon: Int,
    accent: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            AppIcon(icon, Modifier.size(20.dp), tint = accent)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = accent)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppIcon(R.drawable.ic_chevron_right, Modifier.size(18.dp), tint = accent)
    }
}
