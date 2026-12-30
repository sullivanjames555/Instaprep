@file:OptIn(ExperimentalMaterial3Api::class)

package com.instaprep.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import com.instaprep.app.data.Slot
import com.instaprep.app.ui.components.whole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Finds foods: your saved foods, everyday foods and the built-in USDA list (offline, as you type),
 * packaged foods (online, on request) and barcode scans. In [logMode] the pick is also checked off
 * as eaten today ("I just had an apple"); otherwise it's saved to your foods.
 */
@Composable
fun FoodSearchScreen(vm: AppViewModel, logMode: Boolean, onBack: () -> Unit, onOpenFood: (Long) -> Unit) {
    val scope = rememberCoroutineScope()
    val lookup = rememberFoodLookup(vm)
    val recipes by vm.recipes.collectAsState()
    val recipeMatches = remember(lookup.query, recipes, logMode) {
        if (!logMode || lookup.query.isBlank()) emptyList()
        else recipes.filter { !it.isFood && it.title.contains(lookup.query.trim(), ignoreCase = true) }.take(8)
    }

    val menu = lookup.menu
    val lighter = rememberLighterPicks(vm, menu, today = true, morning = slotNow() == Slot.BREAKFAST)
    BackHandler(enabled = menu != null && lookup.picked == null) { lookup.closeMenu() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (logMode) "Log what you ate" else "Add a food") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            item(key = "search") {
                Column {
                    OutlinedTextField(
                        value = lookup.query,
                        onValueChange = lookup::search,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (menu != null) "Search the ${menu.name} menu" else "Search apple, yogurt, big mac…", maxLines = 1) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { if (menu == null) lookup.searchPackaged() }),
                    )
                    if (menu == null) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { lookup.scan() }, shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan barcode")
                        }
                        OutlinedButton(onClick = { lookup.picked = Picked.Manual(null) }, shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Enter by hand")
                        }
                    }
                    if (lookup.busy) CircularProgressIndicator(Modifier.padding(top = 10.dp).size(22.dp))
                    lookup.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
                }
            }

            if (menu != null) {
                restaurantMenu(lookup, menu, lighter)
                return@LazyColumn
            }
            if (lookup.query.isBlank()) restaurantChips(lookup)
            if (lookup.matches.restaurant != null) restaurantMatches(lookup)
            myFoods(lookup) { r -> if (logMode) lookup.picked = Picked.Saved(r) else onOpenFood(r.id) }
            if (recipeMatches.isNotEmpty()) {
                item(key = "h-recipes") { SectionLabel("Your recipes") }
                itemsIndexed(recipeMatches, key = { _, r -> "r${r.id}" }) { _, r ->
                    ResultRow(r.title, "1 serving: ${r.servingLabel}" + (r.calories?.let { " · ${it.whole()} cal" } ?: "")) {
                        lookup.picked = Picked.Saved(r)
                    }
                }
            }
            everydayFoods(lookup)
            if (lookup.matches.restaurant == null) restaurantMatches(lookup)
            moreFoods(lookup)
        }
    }

    lookup.picked?.let { p ->
        ModalBottomSheet(
            onDismissRequest = { lookup.picked = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            FoodForm(
                vm = vm,
                picked = p,
                mode = if (logMode) FoodFormMode.LOG else FoodFormMode.SAVE,
                actionLabel = if (logMode) "Log as eaten today" else "Save to my foods",
                onDone = { choice ->
                    scope.launch(Dispatchers.Main) {
                        val id = if (p is Picked.Saved) p.recipe.id else vm.saveFood(choice.name, choice.info!!, choice.category)
                        lookup.picked = null
                        if (logMode) {
                            vm.logEaten(id, choice.slot, choice.amount)
                            onBack()
                        } else {
                            lookup.message = "Saved \"${choice.name}\" to your foods."
                            lookup.refresh()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding(),
            )
        }
    }
}
