@file:OptIn(ExperimentalMaterial3Api::class)

package com.instaprep.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.domain.CalorieFinding
import com.instaprep.app.ui.components.AppCard
import com.instaprep.app.ui.components.CalorieNote
import com.instaprep.app.ui.components.whole

/** A recipe with its calorie check, sorted into the groups the screen shows. */
private typealias Checked = Pair<RecipeEntity, CalorieFinding>

/** Every recipe's listed calories next to what its ingredients add up to. */
@Composable
fun CalorieCheckScreen(vm: AppViewModel, onBack: () -> Unit, onOpenRecipe: (Long) -> Unit) {
    val recipes by vm.recipes.collectAsState()
    val checks by vm.calorieChecks.collectAsState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Calorie check") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        val found = checks
        val all: List<Checked> = if (found == null) emptyList() else recipes.mapNotNull { r -> found[r.id]?.let { r to it } }
        val (estimated, listed) = all.partition { it.first.isEstimated }
        val off = listed.filter { it.second.looksOff }
        val missing = listed.filter { it.second.verdict == CalorieFinding.Verdict.NOT_LISTED }
        val unsure = listed.filter { it.second.verdict == CalorieFinding.Verdict.CANT_TELL }
        val fine = listed.filter { it.second.verdict == CalorieFinding.Verdict.LOOKS_RIGHT }

        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    if (found == null) "Adding up your recipes…"
                    else "InstaPrep adds up each recipe's ingredients and compares a serving with what the recipe lists. " +
                        "Nothing changes unless you tap a button, and you can always go back.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            group(vm, "Worth a look", off, onOpenRecipe)
            if (missing.isNotEmpty()) {
                item(key = "missing-title") { GroupTitle("No calories listed", missing.size) }
                item(key = "missing-fill") {
                    Button(onClick = { vm.fillMissingCalories() }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (missing.size == 1) "Use the estimate for this one" else "Use the estimates for all ${missing.size}")
                    }
                }
                cards(vm, missing, onOpenRecipe)
            }
            group(vm, "Couldn't check", unsure, onOpenRecipe)
            group(vm, "Using an estimate", estimated, onOpenRecipe)
            if (fine.isNotEmpty()) {
                item(key = "fine-title") { GroupTitle("Looks right", fine.size) }
                item(key = "fine") {
                    AppCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            fine.forEach { (r, f) ->
                                Row(Modifier.fillMaxWidth().clickable { onOpenRecipe(r.id) }.padding(vertical = 10.dp)) {
                                    Text(r.title, Modifier.weight(1f).padding(end = 10.dp), style = MaterialTheme.typography.bodyMedium)
                                    Text("${f.listed?.whole()} cal", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.group(vm: AppViewModel, title: String, list: List<Checked>, onOpen: (Long) -> Unit) {
    if (list.isEmpty()) return
    item(key = title) { GroupTitle(title, list.size) }
    cards(vm, list, onOpen)
}

private fun LazyListScope.cards(vm: AppViewModel, list: List<Checked>, onOpen: (Long) -> Unit) {
    items(list, key = { it.first.id }) { (r, finding) ->
        AppCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)) {
                Text(r.title, style = MaterialTheme.typography.titleMedium)
                CalorieNote(
                    finding = finding,
                    estimated = r.isEstimated,
                    onUse = { vm.useEstimate(r) },
                    onUndo = { vm.useListedNutrition(r) },
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun GroupTitle(title: String, count: Int) {
    Text("$title ($count)", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 10.dp))
}
