@file:OptIn(ExperimentalMaterial3Api::class)

package com.instaprep.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.instaprep.app.domain.DietCheck
import com.instaprep.app.domain.DietIssue
import androidx.compose.material.icons.filled.Warning
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import com.instaprep.app.AppViewModel
import com.instaprep.app.data.Categories
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.ui.components.AppCard
import com.instaprep.app.ui.components.EmptyState
import com.instaprep.app.ui.components.EyebrowText
import com.instaprep.app.ui.components.RecipeImage
import com.instaprep.app.ui.components.shortStats

private const val ALL = "All"
private const val FAVORITES = "Favorites"

@Composable
fun RecipesScreen(vm: AppViewModel, onOpenRecipe: (Long) -> Unit, onImport: () -> Unit, onAddFood: () -> Unit) {
    val everything by vm.recipes.collectAsState()
    var showFoods by rememberSaveable { mutableStateOf(false) }
    val recipes = remember(everything, showFoods) { everything.filter { it.isFood == showFoods } }
    val members by vm.members.collectAsState()
    // Short badge per recipe: allergy beats dislike.
    val badges = remember(recipes, members) {
        recipes.associate { r ->
            val issues = DietCheck.check(r.title, r.ingredients, members)
            r.id to when {
                issues.any { it.kind == DietIssue.Kind.ALLERGY } -> "Allergy"
                issues.any { it.kind == DietIssue.Kind.DISLIKE } -> "Disliked"
                else -> null
            }
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ALL) }
    var sort by rememberSaveable { mutableStateOf(SORT_NAME) }
    var sortMenu by remember { mutableStateOf(false) }
    val filters = listOf(ALL, FAVORITES) + Categories.all
    val shown = remember(recipes, query, filter, sort) {
        recipes.filter { r ->
            val matchesFilter = when (filter) {
                ALL -> true
                FAVORITES -> r.favorite
                else -> r.categoryOrDefault == filter
            }
            val q = query.trim()
            matchesFilter && (
                q.isEmpty() || r.title.contains(q, true) || r.tagList.any { it.contains(q, true) } ||
                    r.ingredients.any { it.contains(q, true) }
                )
        }.let { list ->
            when (sort) {
                // Unrated recipes go last; ties broken by name.
                SORT_RATING -> list.sortedWith(compareByDescending<RecipeEntity> { it.rating ?: 0 }.thenBy { it.title.lowercase() })
                SORT_PROTEIN -> list.sortedWith(compareByDescending<RecipeEntity> { it.protein ?: -1.0 }.thenBy { it.title.lowercase() })
                SORT_NEWEST -> list.sortedByDescending { it.createdAt }
                else -> list.sortedBy { it.title.lowercase() }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = if (showFoods) onAddFood else onImport,
                // The button's text isn't read by screen readers, so the icon carries the label.
                icon = { Icon(Icons.Filled.Add, contentDescription = if (showFoods) "Add food" else "Add recipe") },
                text = { Text(if (showFoods) "Add food" else "Add recipe") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 158.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EyebrowText("Recipe library")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showFoods, onClick = { showFoods = false; filter = ALL },
                            label = { Text("Recipes (${everything.count { !it.isFood }})") },
                        )
                        FilterChip(
                            selected = showFoods, onClick = { showFoods = true; filter = ALL },
                            label = { Text("Foods (${everything.count { it.isFood }})") },
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${recipes.size} ${if (showFoods) "foods" else "recipes"}", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                        Box {
                            TextButton(onClick = { sortMenu = true }) {
                                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(" $sort")
                            }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                listOf(SORT_NAME, SORT_RATING, SORT_PROTEIN, SORT_NEWEST).forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option) },
                                        onClick = { sort = option; sortMenu = false },
                                        trailingIcon = { if (option == sort) Icon(Icons.Filled.Check, contentDescription = null) },
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Search name, ingredient or tag") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filters) { f ->
                            FilterChip(
                                selected = filter == f,
                                onClick = { filter = f },
                                label = { Text(f) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        title = if (recipes.isEmpty()) (if (showFoods) "No foods yet" else "No recipes yet") else "No matches",
                        body = when {
                            recipes.isNotEmpty() -> "Try another search or filter."
                            showFoods -> "Add simple foods like an apple or a yogurt cup: search about 7,400 common foods, packaged brands, or scan a barcode."
                            else -> "Import a recipe from a link, pasted text or a photo."
                        },
                    )
                }
            }
            items(shown, key = { it.id }) { recipe ->
                RecipeGridCard(recipe, badges[recipe.id], onClick = { onOpenRecipe(recipe.id) }, onFavorite = { vm.toggleFavorite(recipe) })
            }
        }
    }
}

@Composable
private fun RecipeGridCard(recipe: RecipeEntity, badge: String?, onClick: () -> Unit, onFavorite: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Column {
            Box {
                RecipeImage(recipe.imagePath, recipe.title, Modifier.fillMaxWidth().height(122.dp), maxSize = 600)
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                ) {
                    IconButton(onClick = onFavorite) {
                        Icon(
                            if (recipe.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = if (recipe.favorite) "Remove from favorites" else "Add to favorites",
                            tint = if (recipe.favorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (badge != null) {
                    val allergy = badge == "Allergy"
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (allergy) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (allergy) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (allergy) Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(14.dp))
                            Text(if (allergy) " Allergy" else "Disliked", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            Column(Modifier.padding(12.dp)) {
                Text(recipe.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(recipe.rating?.let { "★ $it/10" }, recipe.categoryOrDefault, recipe.shortStats())
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private const val SORT_NAME = "A to Z"
private const val SORT_RATING = "Top rated"
private const val SORT_PROTEIN = "Most protein"
private const val SORT_NEWEST = "Newest"
