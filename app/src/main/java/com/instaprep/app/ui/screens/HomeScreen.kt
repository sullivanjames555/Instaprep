package com.instaprep.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import com.instaprep.app.data.Slot
import com.instaprep.app.domain.Weeks
import com.instaprep.app.ui.components.AppCard
import com.instaprep.app.ui.components.EyebrowText
import com.instaprep.app.ui.components.MetricTile
import com.instaprep.app.ui.components.RecipeImage
import com.instaprep.app.ui.components.SectionHeader
import com.instaprep.app.ui.components.whole
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun HomeScreen(
    vm: AppViewModel,
    onOpenRecipe: (Long) -> Unit,
    onGoPlan: () -> Unit,
    onGoShop: () -> Unit,
    onImport: () -> Unit,
) {
    val recipes by vm.recipes.collectAsState()
    val upcoming by vm.upcomingEntries.collectAsState()
    val week by vm.thisWeekEntries.collectAsState()
    val grocery by vm.grocery.collectAsState()
    val byId = remember(recipes) { recipes.associateBy { it.id } }
    val today = LocalDate.now()
    val todayIso = today.toString()
    val todays = upcoming.filter { it.date == todayIso }
    val greeting = when (LocalTime.now().hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }

    // Week numbers (per person: one serving of each planned meal)
    val daysPlanned = week.map { it.date }.distinct().size
    val perDay = week.groupBy { it.date }.map { (_, list) ->
        list.sumOf { byId[it.recipeId]?.calories ?: 0.0 } to list.sumOf { byId[it.recipeId]?.protein ?: 0.0 }
    }
    val avgCal = if (perDay.isEmpty()) null else perDay.sumOf { it.first } / perDay.size
    val avgProtein = if (perDay.isEmpty()) null else perDay.sumOf { it.second } / perDay.size

    // What to cook in the next 7 days, grouped by recipe
    val cookAhead = upcoming.groupBy { it.recipeId }.mapNotNull { (id, list) ->
        val r = byId[id] ?: return@mapNotNull null
        Triple(r, list.map { Weeks.dayShort(Weeks.parse(it.date)) }.distinct(), list.sumOf { it.servings })
    }.sortedBy { (r, _, _) -> upcoming.indexOfFirst { it.recipeId == r.id } }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        EyebrowText(Weeks.dayLong(today))
                        Text(greeting, style = MaterialTheme.typography.headlineMedium)
                    }
                    FilledTonalButton(onClick = onImport) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import")
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        EyebrowText("Today's meals", color = MaterialTheme.colorScheme.onTertiary.copy(alpha = 0.75f))
                        listOf(Slot.BREAKFAST, Slot.LUNCH, Slot.DINNER).forEach { slot ->
                            val entry = todays.firstOrNull { it.slot == slot.name }
                            val recipe = entry?.let { byId[it.recipeId] }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RecipeImage(
                                    path = recipe?.imagePath,
                                    title = recipe?.title ?: "+",
                                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)),
                                    maxSize = 200,
                                    letterSize = 20.dp,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(slot.label, style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        recipe?.title ?: "Nothing planned",
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (recipe != null) {
                                    TextButton(onClick = { onOpenRecipe(recipe.id) }) {
                                        Text("View", color = MaterialTheme.colorScheme.onTertiary)
                                    }
                                } else {
                                    TextButton(onClick = onGoPlan) { Text("Plan", color = MaterialTheme.colorScheme.onTertiary) }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricTile("Meals planned", "${week.size}", "This week", Modifier.weight(1f))
                        MetricTile("Days covered", "$daysPlanned/7", Weeks.rangeLabel(Weeks.startOf(today)), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricTile("Calories a day", avgCal?.let { "${it.whole()}" } ?: "–", "Per person, planned days", Modifier.weight(1f))
                        MetricTile("Protein a day", avgProtein?.let { "${it.whole()} g" } ?: "–", "Per person, planned days", Modifier.weight(1f))
                    }
                }
            }

            item {
                SectionHeader("Cook ahead") { TextButton(onClick = onGoPlan) { Text("Open plan") } }
                Spacer(Modifier.height(6.dp))
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        if (cookAhead.isEmpty()) {
                            Text(
                                "Nothing planned for the next 7 days. Add meals in Plan to get a prep list here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                        cookAhead.take(6).forEach { (recipe, days, servings) ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RecipeImage(
                                    recipe.imagePath, recipe.title,
                                    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)), maxSize = 160, letterSize = 18.dp,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(recipe.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${days.joinToString(", ")} · $servings servings",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { onOpenRecipe(recipe.id) }) { Text("Recipe") }
                            }
                        }
                    }
                }
            }

            if (grocery.weekStart == Weeks.startOf(today) && grocery.total > 0) {
                item {
                    AppCard(Modifier.fillMaxWidth(), onClick = onGoShop) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.ShoppingCart, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Text("This week's groceries", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Text("${grocery.done}/${grocery.total}", fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { if (grocery.total == 0) 0f else grocery.done.toFloat() / grocery.total },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            item {
                val tip = if (recipes.isEmpty()) "Import your first recipe to get started." else
                    shortTip(recipes.size, todays.isEmpty())
                Text(tip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun shortTip(recipeCount: Int, nothingToday: Boolean): String =
    if (nothingToday) "You have $recipeCount recipes. Tap Plan to fill today." else "Tip: share a recipe page from Chrome straight into InstaPrep."

