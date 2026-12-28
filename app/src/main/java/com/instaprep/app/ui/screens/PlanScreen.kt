@file:OptIn(ExperimentalMaterial3Api::class)

package com.instaprep.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import com.instaprep.app.ui.components.SnackSuggestions
import com.instaprep.app.domain.SnackSuggest
import com.instaprep.app.ui.components.ServingsEatenDialog
import com.instaprep.app.ui.components.PersonPicker
import com.instaprep.app.ui.components.IntakeSummary
import com.instaprep.app.ui.components.EatenCheck
import com.instaprep.app.domain.Intake
import com.instaprep.app.data.Categories
import androidx.compose.material.icons.filled.SwapHoriz
import com.instaprep.app.data.PlanEntryEntity
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.Slot
import com.instaprep.app.domain.Weeks
import com.instaprep.app.ui.components.AppCard
import com.instaprep.app.ui.components.EyebrowText
import com.instaprep.app.ui.components.RecipeImage
import com.instaprep.app.ui.components.Stepper
import com.instaprep.app.ui.components.shortStats
import java.time.LocalDate

@Composable
fun PlanScreen(vm: AppViewModel, onOpenRecipe: (Long) -> Unit) {
    val weekStart by vm.weekStart.collectAsState()
    val entries by vm.weekEntries.collectAsState()
    val recipes by vm.recipes.collectAsState()
    val byId = remember(recipes) { recipes.associateBy { it.id } }
    val days = remember(weekStart) { Weeks.days(weekStart) }
    val today = LocalDate.now()
    var selected by rememberSaveable(weekStart.toString()) { mutableIntStateOf(days.indexOf(today).coerceAtLeast(0)) }
    var pickerSlot by remember { mutableStateOf<Slot?>(null) }
    var swapFor by remember { mutableStateOf<PlanEntryEntity?>(null) }
    var servingsFor by remember { mutableStateOf<PlanEntryEntity?>(null) }
    val eaten by vm.eaten.collectAsState()
    val who by vm.tracked.collectAsState()
    val members by vm.members.collectAsState()
    val day = days[selected.coerceIn(0, 6)]
    val dayIso = day.toString()
    val dayEntries = entries.filter { it.date == dayIso }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
              Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        EyebrowText("Meal plan")
                        Text(Weeks.rangeLabel(weekStart), style = MaterialTheme.typography.headlineSmall)
                    }
                    FilledTonalIconButton(onClick = { vm.shiftWeek(-1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous week")
                    }
                    FilledTonalIconButton(onClick = { vm.shiftWeek(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next week")
                    }
                }
                if (weekStart != Weeks.startOf(today)) {
                    TextButton(onClick = { vm.goToThisWeek() }, contentPadding = PaddingValues(0.dp)) { Text("Back to this week") }
                }
              }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    days.forEachIndexed { i, d ->
                        val isSelected = i == selected
                        val count = entries.count { it.date == d.toString() }
                        Surface(
                            onClick = { selected = i },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.weight(1f).height(72.dp),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Text(Weeks.dayShort(d), style = MaterialTheme.typography.labelSmall)
                                Text(
                                    "${d.dayOfMonth}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (d == today) FontWeight.ExtraBold else FontWeight.SemiBold,
                                )
                                Box(
                                    Modifier
                                        .padding(top = 4.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                count == 0 -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0f)
                                                isSelected -> MaterialTheme.colorScheme.onPrimary
                                                else -> MaterialTheme.colorScheme.secondary
                                            },
                                        ),
                                )
                            }
                        }
                    }
                }
            }

            item {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(Weeks.dayLong(day), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (dayEntries.isNotEmpty()) {
                    PersonPicker(members, who.id, onPick = { vm.track(it) })
                    val intake = Intake.forDay(dayIso, who.id, who.portion, dayEntries, eaten, byId)
                    val left = SnackSuggest.caloriesLeft(who.calorieTarget, intake)
                    if (left != null && !day.isBefore(today)) {
                        AppCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            SnackSuggestions(
                                left = left,
                                suggestions = SnackSuggest.suggest(recipes, left, dayEntries.map { it.recipeId }.toSet()),
                                onAdd = { vm.addToPlan(it, day, Slot.SNACK, servings = 1) },
                                onOpen = onOpenRecipe,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                    if (intake.eatenEntryIds.isNotEmpty()) {
                        AppCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            IntakeSummary(intake, who, modifier = Modifier.padding(14.dp))
                        }
                    } else if (!day.isAfter(today)) {
                        Text(
                            "Tap the circle next to a meal once it's eaten to tally ${if (who.id == 0L) "your" else who.name + "'s"} calories.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
              }
            }

            items(Slot.entries, key = { it.name }) { slot ->
                SlotCard(
                    slot = slot,
                    entries = dayEntries.filter { it.slot == slot.name },
                    byId = byId,
                    onAdd = { pickerSlot = slot },
                    onOpen = onOpenRecipe,
                    onUpdate = { vm.updateEntry(it) },
                    onRemove = { vm.removeEntry(it) },
                    eatenServings = { id -> eaten.firstOrNull { it.planEntryId == id && it.memberId == who.id }?.servings },
                    who = who.name,
                    onToggleEaten = { vm.toggleEaten(it) },
                    onServingsEaten = { servingsFor = it },
                    onSwap = { swapFor = it },
                )
            }
        }
    }

    swapFor?.let { entry ->
        val swapSlot = Slot.of(entry.slot)
        RecipePickerSheet(
            recipes = recipes,
            preferredCategory = swapSlot.category,
            title = "Swap ${swapSlot.label.lowercase()} · ${Weeks.dayShort(day)} ${day.dayOfMonth}",
            onDismiss = { swapFor = null },
            onPick = { recipe ->
                vm.swapEntry(entry, recipe)
                swapFor = null
            },
        )
    }
    servingsFor?.let { entry ->
        ServingsEatenDialog(
            who = who.name,
            current = eaten.firstOrNull { it.planEntryId == entry.id && it.memberId == who.id }?.servings ?: who.portion,
            onPick = { vm.setEatenServings(entry, it); servingsFor = null },
            onDismiss = { servingsFor = null },
        )
    }

    val slot = pickerSlot
    if (slot != null) {
        RecipePickerSheet(
            recipes = recipes,
            preferredCategory = slot.category,
            title = "${slot.label} · ${Weeks.dayShort(day)} ${day.dayOfMonth}",
            onDismiss = { pickerSlot = null },
            onPick = { recipe ->
                vm.addToPlan(recipe, day, slot)
                pickerSlot = null
            },
        )
    }
}

@Composable
private fun SlotCard(
    slot: Slot,
    entries: List<PlanEntryEntity>,
    byId: Map<Long, RecipeEntity>,
    onAdd: () -> Unit,
    onOpen: (Long) -> Unit,
    onUpdate: (PlanEntryEntity) -> Unit,
    onRemove: (PlanEntryEntity) -> Unit,
    eatenServings: (Long) -> Double?,
    who: String,
    onToggleEaten: (PlanEntryEntity) -> Unit,
    onServingsEaten: (PlanEntryEntity) -> Unit,
    onSwap: (PlanEntryEntity) -> Unit,
) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(slot.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onAdd) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }
            if (entries.isEmpty()) {
                Text(
                    "Nothing planned",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            entries.forEach { entry ->
                val recipe = byId[entry.recipeId]
                Column(Modifier.padding(vertical = 6.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = recipe != null) { recipe?.let { onOpen(it.id) } },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val ate = eatenServings(entry.id)
                        EatenCheck(eaten = ate != null, who = who, onToggle = { onToggleEaten(entry) })
                        RecipeImage(
                            recipe?.imagePath, recipe?.title ?: "?",
                            Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)), maxSize = 200, letterSize = 20.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                recipe?.title ?: "Deleted recipe",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            recipe?.shortStats()?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (ate != null) {
                                Text(
                                    "Ate ${Intake.servingsLabel(ate)} serving${if (ate > 1.0) "s" else ""} · change",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { onServingsEaten(entry) },
                                )
                            }
                        }
                        IconButton(onClick = { onUpdate(entry.copy(locked = !entry.locked)) }) {
                            Icon(
                                if (entry.locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                contentDescription = if (entry.locked) "Unlock meal" else "Lock meal",
                                tint = if (entry.locked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onRemove(entry) }, enabled = !entry.locked) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove from plan")
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text(
                            "Servings",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        if (eatenServings(entry.id) == null && recipe != null && !entry.locked) {
                            TextButton(onClick = { onSwap(entry) }) {
                                Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Swap")
                            }
                        }
                        Stepper(value = entry.servings, onChange = { onUpdate(entry.copy(servings = it)) })
                    }
                }
            }
        }
    }
}

@Composable
fun RecipePickerSheet(
    recipes: List<RecipeEntity>,
    preferredCategory: String?,
    title: String,
    onDismiss: () -> Unit,
    onPick: (RecipeEntity) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val sorted = remember(recipes, query, preferredCategory) {
        recipes
            .filter { query.isBlank() || it.title.contains(query, ignoreCase = true) }
            .sortedWith(
                compareByDescending<RecipeEntity> {
                    it.categoryOrDefault == preferredCategory ||
                        (preferredCategory == Categories.SNACK && it.categoryOrDefault == Categories.DESSERT)
                }
                    .thenByDescending { it.favorite }
                    .thenBy { it.title.lowercase() },
            )
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxHeight(0.92f).padding(horizontal = 16.dp)) {
            Text("Add to $title", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search recipes") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(sorted, key = { it.id }) { recipe ->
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
        }
    }
}
