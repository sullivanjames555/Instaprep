@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.instaprep.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import com.instaprep.app.domain.CheckedLine
import com.instaprep.app.domain.FoodAmounts
import com.instaprep.app.domain.FoodInfo
import com.instaprep.app.domain.IngredientMatch
import com.instaprep.app.domain.IngredientParser
import com.instaprep.app.domain.Nutrients
import com.instaprep.app.importer.FoodHit
import com.instaprep.app.ui.components.DietWarnings
import com.instaprep.app.ui.components.whole
import kotlinx.coroutines.delay

/** What the ingredient sheet was opened for: line [index] of the recipe, or a new ingredient when it's null. */
data class IngredientTarget(val index: Int?, val line: String, val match: IngredientMatch?, val scan: Boolean = false)

private data class ChosenFood(val name: String, val info: FoodInfo)

/** One ingredient line with what it was counted as. Tap it to match it to a food, change it or leave it out. */
@Composable
fun IngredientRow(line: String, readings: List<CheckedLine>?, onClick: () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val unknown = readings?.any { it is CheckedLine.Unknown } == true
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Match or change", onClick = onClick)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(line, style = MaterialTheme.typography.bodyLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (readings?.any { it is CheckedLine.Matched } == true) {
                        Icon(
                            Icons.Filled.CheckCircle, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        readings?.let { readingText(it) } ?: "Counting…",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (unknown) MaterialTheme.colorScheme.error else soft,
                    )
                }
            }
            val calories = readings?.mapNotNull { it.nutrients?.calories }?.takeIf { it.isNotEmpty() }?.sum()
            Text(calories?.let { "${it.whole()} cal" } ?: "–", style = MaterialTheme.typography.titleSmall)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

/** "Guess: 680 g ground turkey", "Your match: 680 g Jennie-O turkey", "Not counted: optional". */
internal fun readingText(readings: List<CheckedLine>): String {
    val counted = readings.filterIsInstance<CheckedLine.Counted>()
    return when (val first = readings.firstOrNull()) {
        null -> ""
        is CheckedLine.Matched -> "Your match: " + (first.match.grams?.let { "${it.whole()} g " } ?: "") + first.match.name
        is CheckedLine.Unknown -> "Not counted: ${first.why}. Tap to match it"
        is CheckedLine.LeftOut -> "Not counted: ${first.why}"
        is CheckedLine.Nothing -> if (counted.isEmpty()) "Next to no calories" else guessText(counted)
        is CheckedLine.Counted -> guessText(counted)
    }
}

private fun guessText(counted: List<CheckedLine.Counted>) =
    "Guess: " + counted.joinToString(" + ") { "${it.grams.whole().coerceAtLeast(1)} g ${it.food.label}" }

private fun nutritionText(n: Nutrients): String = listOfNotNull(
    n.calories?.let { "${it.whole()} cal" }, n.protein?.let { "${it.whole()} g protein" },
    n.carbs?.let { "${it.whole()} g carbs" }, n.fat?.let { "${it.whole()} g fat" },
).joinToString(" · ")

/**
 * Finds the food for one ingredient: common ingredients, products you've matched before, your foods, the USDA
 * list, packaged foods, a barcode, or the numbers from a label. Then asks how much of it the recipe uses.
 * [onSave] gets the ingredient's wording and its food; no food means InstaPrep's guess is used.
 */
@Composable
fun IngredientSheet(
    vm: AppViewModel,
    target: IngredientTarget,
    onDismiss: () -> Unit,
    onSave: (line: String, match: IngredientMatch?) -> Unit,
    onRemove: () -> Unit,
) {
    val isNew = target.index == null
    val lookup = rememberFoodLookup(vm)
    var line by remember(target) { mutableStateOf(target.line) }
    var chosen by remember(target) { mutableStateOf(target.match?.let { m -> m.food?.let { ChosenFood(m.name, it) } }) }
    val guess by produceState<CheckedLine?>(null, line) { value = if (line.isBlank()) null else vm.readIngredient(line) }
    val common by produceState(emptyList<FoodHit>(), lookup.query) { value = vm.searchIngredients(lookup.query) }
    val used by produceState(emptyList<IngredientMatch>(), lookup.query) { value = vm.foodsUsedInRecipes(lookup.query) }

    LaunchedEffect(target) {
        if (!isNew) {
            // Search for the plain name of what InstaPrep thinks it is, or for the line's own words.
            val read = vm.readIngredient(target.line)
            val name = if (read is CheckedLine.Counted) read.food.name.replace(Regex("^\\d+ "), "")
            else IngredientParser.parse(target.line).name.split(' ').take(4).joinToString(" ")
            lookup.search(name)
        }
        if (target.scan) lookup.scan()
    }
    // A search hit, a scan or a saved food goes on to "how much"; a label is typed in first.
    LaunchedEffect(lookup.picked) {
        when (val p = lookup.picked) {
            is Picked.Hit -> { chosen = ChosenFood(p.hit.name, p.hit.info); lookup.picked = null }
            is Picked.Saved -> {
                FoodInfo.fromJson(p.recipe.foodInfo)?.let { chosen = ChosenFood(p.recipe.title, it) }
                lookup.picked = null
            }
            else -> Unit
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val food = chosen
        val manual = lookup.picked as? Picked.Manual
        when {
            food != null -> Column(Modifier.fillMaxHeight(0.92f).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                BackHandler { chosen = null }
                SheetHeader("How much goes in?", onBack = { chosen = null })
                AmountForm(
                    vm = vm,
                    food = food,
                    line = line.takeUnless { isNew },
                    guess = guess,
                    current = target.match?.takeIf { it.food == food.info },
                    onDone = onSave,
                )
            }
            manual != null -> Column(Modifier.fillMaxHeight(0.92f).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                BackHandler { lookup.picked = null }
                SheetHeader("From the label", onBack = { lookup.picked = null })
                FoodForm(
                    vm = vm,
                    picked = manual,
                    mode = FoodFormMode.INGREDIENT,
                    actionLabel = "Next: how much",
                    onDone = { choice ->
                        choice.info?.let { chosen = ChosenFood(choice.name, FoodAmounts.withWeight(it)) }
                        lookup.picked = null
                    },
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            }
            else -> LazyColumn(
                Modifier.fillMaxHeight(0.92f).imePadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
            ) {
                item(key = "top") {
                    if (isNew) {
                        Text("Add an ingredient", style = MaterialTheme.typography.titleLarge)
                    } else {
                        CurrentIngredient(
                            line = line,
                            changed = line.trim() != target.line,
                            onLine = { line = it.replace("\n", " ") },
                            reading = when {
                                target.match?.isLeftOut == true -> CheckedLine.LeftOut(line, "you left it out")
                                target.match != null -> CheckedLine.Matched(line, target.match.forLine(line))
                                else -> guess
                            },
                            onKeep = { onSave(line.trim(), target.match?.forLine(line.trim())) },
                            onGuess = if (target.match != null) ({ onSave(line.trim(), null) }) else null,
                            onLeaveOut = if (target.match?.isLeftOut == true) null else ({ onSave(line.trim(), IngredientMatch.leftOut(line.trim())) }),
                            onRemove = onRemove,
                        )
                        Text("Match it to a food", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
                        Text(
                            "Scan or pick what you actually use for exact calories.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
                item(key = "search") {
                    Column {
                        OutlinedTextField(
                            value = lookup.query,
                            onValueChange = lookup::search,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Search foods, e.g. ground turkey", maxLines = 1) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { lookup.searchPackaged() }),
                        )
                        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { lookup.scan() }, shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Scan barcode")
                            }
                            OutlinedButton(onClick = { lookup.picked = Picked.Manual(null) }, shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Type the label")
                            }
                        }
                        if (lookup.busy) CircularProgressIndicator(Modifier.padding(top = 10.dp).size(22.dp))
                        lookup.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
                    }
                }
                if (used.isNotEmpty()) {
                    item(key = "h-used") { SectionLabel("Used in your recipes") }
                    itemsIndexed(used, key = { i, _ -> "used$i" }) { _, m ->
                        m.food?.let { f ->
                            val portion = f.nutrientsFor()?.let { "${f.portion.label}: ${nutritionText(it)}" }
                            ResultRow(m.name, listOfNotNull(f.brand, portion).joinToString(" · ")) { chosen = ChosenFood(m.name, f) }
                        }
                    }
                }
                if (common.isNotEmpty()) {
                    item(key = "h-common") { SectionLabel("Ingredients") }
                    itemsIndexed(common, key = { i, _ -> "c$i" }) { _, hit -> HitRow(hit) { chosen = ChosenFood(hit.name, hit.info) } }
                }
                myFoods(lookup) { r -> lookup.picked = Picked.Saved(r) }
                if (lookup.query.isNotBlank()) {
                    everydayFoods(lookup)
                    moreFoods(lookup)
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to search") }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

/** The ingredient as it is now: its wording, what it counts as, and what can be done with it besides matching. */
@Composable
private fun CurrentIngredient(
    line: String,
    changed: Boolean,
    onLine: (String) -> Unit,
    reading: CheckedLine?,
    onKeep: () -> Unit,
    onGuess: (() -> Unit)?,
    onLeaveOut: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    Column {
        OutlinedTextField(
            value = line,
            onValueChange = onLine,
            label = { Text("Ingredient") },
            modifier = Modifier.fillMaxWidth(),
            maxLines = 3,
            shape = RoundedCornerShape(14.dp),
        )
        reading?.let { r ->
            Text(
                readingText(listOf(r)).removeSuffix(". Tap to match it") + (r.nutrients?.let { " · ${nutritionText(it)}" } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = onKeep, enabled = line.isNotBlank(), shape = RoundedCornerShape(14.dp)) { Text(if (changed) "Save" else "Keep as is") }
            onGuess?.let { TextButton(onClick = it, enabled = line.isNotBlank()) { Text("Use the guess") } }
            onLeaveOut?.let { TextButton(onClick = it, enabled = line.isNotBlank()) { Text("Don't count it") } }
            TextButton(onClick = onRemove) { Text("Remove") }
        }
    }
}

/**
 * How much of the food the whole recipe uses. For a line that's already in the recipe the amount is read from it;
 * for a new ingredient the line is written from the amount.
 */
@Composable
private fun AmountForm(
    vm: AppViewModel,
    food: ChosenFood,
    line: String?,
    guess: CheckedLine?,
    current: IngredientMatch?,
    onDone: (String, IngredientMatch?) -> Unit,
) {
    val units = remember(food) { FoodAmounts.units(food.info) }
    val start = remember(food, line, guess, current) {
        when {
            current != null -> (if (line != null) current.forLine(line) else current).let { it.amount to it.unit }
            line != null -> FoodAmounts.suggest(line, guess, food.info)
            else -> 1.0 to FoodAmounts.usualUnit(food.name, food.info)
        }
    }
    var amountText by remember(start) { mutableStateOf(FoodAmounts.amountText(start.first)) }
    var unit by remember(start) { mutableStateOf(units.firstOrNull { it.label == start.second.label } ?: start.second) }
    val amount = FoodAmounts.amount(amountText)
    val nameInRecipe = remember(food) { FoodAmounts.nameInRecipe(food.name, food.info.source) }
    var ownWording by remember(food) { mutableStateOf<String?>(null) }
    val written = ownWording ?: FoodAmounts.lineFor(nameInRecipe, amount ?: 1.0, unit)
    val finalLine = (line ?: written).trim()
    val match = amount?.let { IngredientMatch(finalLine, food.name, food.info, it, unit) }
    val issues = remember(food) { vm.dietIssues(food.name, emptyList()) }

    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(food.name, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (line != null) {
            Text("For: $line", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DietWarnings(issues, anyoneHasLists = true)
        OutlinedTextField(
            value = amountText,
            onValueChange = { v -> amountText = v.filter { it.isDigit() || it in "./ ½¼¾⅓⅔⅛" }.take(8) },
            label = { Text("Amount in the whole recipe") },
            suffix = { Text(FoodAmounts.unitName(unit)) },
            isError = amount == null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            units.forEach { u ->
                FilterChip(
                    selected = u.label == unit.label,
                    onClick = {
                        // Matching a line: switch from pounds to grams without changing how much it is.
                        val grams = amount?.let { a -> unit.grams?.times(a) }
                        if (line != null && grams != null && u.grams != null) amountText = FoodAmounts.amountText(grams / u.grams)
                        unit = u
                    },
                    label = { Text(FoodAmounts.unitName(u)) },
                )
            }
        }
        Text(
            if (match == null) "Type an amount" else nutritionText(match.nutrients).ifBlank { "No nutrition listed" },
            style = MaterialTheme.typography.titleMedium,
        )
        match?.grams?.takeIf { unit.label != FoodAmounts.GRAM.label }?.let {
            Text("${it.whole()} g in the whole recipe", style = MaterialTheme.typography.bodySmall)
        }
        if (line == null) {
            OutlinedTextField(
                value = written,
                onValueChange = { ownWording = it.replace("\n", " ") },
                label = { Text("How it reads in the recipe") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
            )
        }
        Text(
            "Nutrition from ${food.info.sourceLabel}${food.info.brand?.let { " · $it" } ?: ""}." +
                if (food.info.source == FoodInfo.SOURCE_OFF) " Community-entered; check it against the label." else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { if (match != null) onDone(finalLine, match) },
            enabled = match != null && finalLine.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) { Text(if (line == null) "Add to recipe" else "Use this food") }
        Spacer(Modifier.height(4.dp))
    }
}

/** A box for typing an ingredient instead of looking it up. Pasting a whole list adds every line. */
@Composable
fun TypeIngredient(value: String, onChange: (String) -> Unit, onAdd: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { if ('\n' in it) onAdd(it) else onChange(it) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Or type one, e.g. 2 cups cooked rice") },
        trailingIcon = { TextButton(onClick = { onAdd(value) }, enabled = value.isNotBlank()) { Text("Add") } },
        maxLines = 3,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (value.isNotBlank()) onAdd(value) }),
    )
}
