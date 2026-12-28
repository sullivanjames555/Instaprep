@file:OptIn(ExperimentalMaterial3Api::class)

package com.instaprep.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import com.instaprep.app.data.Categories
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.ui.components.RecipeImage
import com.instaprep.app.ui.components.shortStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** How many easy foods to show above your snack recipes before you've typed anything. */
private const val EASY_FIRST = 8

private enum class PickerTab(val label: String) { ALL("All"), RECIPES("Recipes"), SNACKS("Snacks & foods") }

/**
 * Picks something for a meal: one of your recipes, or a simple food (an apple, string cheese, a
 * yogurt) from your foods, the built-in list, packaged foods or a barcode. [onPick] gets the id and
 * how many to plan; null means the household's usual number of servings (recipes).
 */
@Composable
fun MealPickerSheet(
    vm: AppViewModel,
    title: String,
    actionLabel: String,
    preferredCategory: String?,
    onDismiss: () -> Unit,
    onPick: (recipeId: Long, servings: Int?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val lookup = rememberFoodLookup(vm)
    val everything by vm.recipes.collectAsState()
    var tab by remember { mutableStateOf(if (preferredCategory == Categories.SNACK) PickerTab.SNACKS else PickerTab.ALL) }
    val recipes = remember(everything, lookup.query, preferredCategory, tab) {
        val q = lookup.query.trim()
        fun snacky(r: RecipeEntity) = r.categoryOrDefault == Categories.SNACK || r.categoryOrDefault == Categories.DESSERT
        everything
            .filter { !it.isFood && (q.isEmpty() || it.title.contains(q, ignoreCase = true)) }
            .filter { tab != PickerTab.SNACKS || snacky(it) }
            .sortedWith(
                compareByDescending<RecipeEntity> {
                    it.categoryOrDefault == preferredCategory || (preferredCategory == Categories.SNACK && snacky(it))
                }
                    .thenByDescending { it.favorite }
                    .thenBy { it.title.lowercase() },
            )
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val picked = lookup.picked
        if (picked != null) {
            BackHandler { lookup.picked = null }
            Column(
                Modifier
                    .fillMaxHeight(0.92f)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { lookup.picked = null }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to search")
                    }
                    Text(title, style = MaterialTheme.typography.titleMedium)
                }
                FoodForm(
                    vm = vm,
                    picked = picked,
                    mode = FoodFormMode.PLAN,
                    actionLabel = actionLabel,
                    onDone = { choice ->
                        scope.launch(Dispatchers.Main) {
                            val id = if (picked is Picked.Saved) picked.recipe.id else vm.saveFood(choice.name, choice.info!!, choice.category)
                            onPick(id, choice.amount.toInt())
                        }
                    },
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            }
        } else {
            Column(Modifier.fillMaxHeight(0.92f).imePadding().padding(horizontal = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = lookup.query,
                    onValueChange = lookup::search,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(if (tab == PickerTab.RECIPES) "Search recipes" else "Search recipes, snacks, foods", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { lookup.scan() }) { Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan a barcode") }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickerTab.entries.forEach { t -> FilterChip(selected = tab == t, onClick = { tab = t }, label = { Text(t.label) }) }
                }
                if (lookup.busy) CircularProgressIndicator(Modifier.padding(vertical = 6.dp).size(22.dp))
                lookup.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 6.dp)) }

                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    val searching = lookup.query.isNotBlank()
                    val showFoods = tab == PickerTab.SNACKS || (tab == PickerTab.ALL && searching)
                    if (showFoods) {
                        myFoods(lookup) { lookup.picked = Picked.Saved(it) }
                        // With nothing typed: a few easy foods, then snack recipes, then the rest.
                        everydayFoods(lookup, to = if (searching) Int.MAX_VALUE else EASY_FIRST)
                    }
                    if (tab == PickerTab.ALL && !searching) {
                        item(key = "snack-link") {
                            ResultRow("Add a snack or simple food", "Apple, string cheese, yogurt, nuts and more") { tab = PickerTab.SNACKS }
                        }
                    }
                    recipeRows(recipes, if (tab == PickerTab.SNACKS) "Snack and dessert recipes" else "Recipes") { onPick(it.id, null) }
                    if (showFoods) {
                        if (!searching) everydayFoods(lookup, from = EASY_FIRST)
                        moreFoods(lookup)
                        item(key = "manual") {
                            TextButton(onClick = { lookup.picked = Picked.Manual(null) }) { Text("Enter a food by hand") }
                        }
                    }
                    if (tab == PickerTab.RECIPES && recipes.isEmpty()) {
                        item(key = "none") {
                            Text("No recipes match.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.recipeRows(recipes: List<RecipeEntity>, label: String, onPick: (RecipeEntity) -> Unit) {
    if (recipes.isEmpty()) return
    item(key = "h-recipes") { SectionLabel(label) }
    items(recipes, key = { "r${it.id}" }) { recipe ->
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { onPick(recipe) }
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RecipeImage(
                recipe.imagePath, recipe.title,
                Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)), maxSize = 200, letterSize = 20.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(recipe.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(recipe.categoryOrDefault, recipe.shortStats()).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
