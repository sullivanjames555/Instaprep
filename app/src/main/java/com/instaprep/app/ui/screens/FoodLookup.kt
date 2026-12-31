@file:OptIn(ExperimentalLayoutApi::class)

package com.instaprep.app.ui.screens

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.instaprep.app.AppViewModel
import com.instaprep.app.FoodMatches
import com.instaprep.app.data.Categories
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.Slot
import com.instaprep.app.domain.FoodInfo
import com.instaprep.app.domain.FoodRecipes
import com.instaprep.app.domain.Intake
import com.instaprep.app.domain.Nutrients
import com.instaprep.app.domain.Portion
import com.instaprep.app.domain.Restaurant
import com.instaprep.app.importer.FoodHit
import com.instaprep.app.ui.components.DietWarnings
import com.instaprep.app.ui.components.Stepper
import com.instaprep.app.ui.components.whole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.LocalTime

/** What the food form is showing: a search hit, a hand-entered food, or something already saved. */
sealed interface Picked {
    data class Hit(val hit: FoodHit) : Picked
    data class Manual(val barcode: String?) : Picked
    data class Saved(val recipe: RecipeEntity) : Picked
}

/** Food search shared by the Foods screen, "Log something" and the plan's add sheet. */
@Stable
class FoodLookup(private val vm: AppViewModel, private val context: Context, private val scope: CoroutineScope) {
    var query by mutableStateOf("")
        private set
    var matches by mutableStateOf(FoodMatches())
        private set
    var packaged by mutableStateOf<List<FoodHit>?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var picked by mutableStateOf<Picked?>(null)

    /** Restaurants with a built-in menu, and the menu being looked at (the search box then filters it). */
    var restaurants by mutableStateOf<List<Restaurant>>(emptyList())
        private set
    var menu by mutableStateOf<Restaurant?>(null)
        private set

    fun openMenu(r: Restaurant) {
        search("")
        menu = r
    }

    fun closeMenu() {
        search("")
        menu = null
    }

    fun search(text: String) {
        query = text
        packaged = null
        message = null
    }

    /** Offline matches; called as you type. */
    suspend fun refresh() {
        if (restaurants.isEmpty()) restaurants = vm.restaurants()
        matches = vm.searchFoods(query)
    }

    /** Brand-name foods, online and only when asked. */
    fun searchPackaged() {
        val q = query.trim()
        if (q.length < 2 || busy) return
        busy = true
        message = null
        scope.launch {
            vm.searchPackaged(q).fold(
                { found ->
                    if (q == query.trim()) {
                        packaged = found
                        if (found.isEmpty()) message = "No packaged foods found for \"$q\"."
                    }
                },
                { message = "Couldn't search packaged foods. Check your connection and try again in a minute." },
            )
            busy = false
        }
    }

    fun scan() {
        if (busy) return
        scope.launch {
            val code = try {
                val options = GmsBarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8)
                    .enableAutoZoom()
                    .build()
                GmsBarcodeScanning.getClient(context, options).startScan().await().rawValue
            } catch (e: CancellationException) {
                ensureActive() // the screen closed; otherwise you just backed out of the scanner
                null
            } catch (e: Exception) {
                message = "The barcode scanner isn't available. It needs Google Play services; try again after it updates."
                null
            } ?: return@launch
            busy = true
            message = null
            vm.lookupBarcode(code).fold(
                { hit ->
                    if (hit != null) picked = Picked.Hit(hit)
                    else {
                        message = "Barcode $code wasn't found (or has no nutrition listed). Enter it from the label instead."
                        picked = Picked.Manual(code)
                    }
                },
                { message = "Couldn't look up that barcode. Check your connection and try again." },
            )
            busy = false
        }
    }
}

@Composable
fun rememberFoodLookup(vm: AppViewModel): FoodLookup {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lookup = remember(vm) { FoodLookup(vm, context, scope) }
    LaunchedEffect(lookup.query) {
        if (lookup.query.isNotEmpty()) delay(200)
        lookup.refresh()
    }
    return lookup
}

// ---------- List pieces ----------

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
    )
}

@Composable
internal fun ResultRow(title: String, detail: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(vertical = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotBlank()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

@Composable
internal fun HitRow(hit: FoodHit, onClick: () -> Unit) {
    val n = hit.perPortion
    val detail = listOfNotNull(
        FoodRecipes.portionText(hit.info.portion),
        n?.calories?.let { "${it.whole()} cal" },
        n?.protein?.let { "${it.whole()} g protein" },
        hit.detail.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    ResultRow(hit.name, detail, onClick)
}

internal fun savedFoodDetail(r: RecipeEntity): String = listOfNotNull(
    r.servingSize, r.calories?.let { "${it.whole()} cal" }, r.protein?.let { "${it.whole()} g protein" },
).joinToString(" · ")

internal fun LazyListScope.myFoods(lookup: FoodLookup, onPick: (RecipeEntity) -> Unit) {
    val mine = lookup.matches.mine
    if (mine.isEmpty()) return
    item(key = "h-mine") { SectionLabel("Your foods") }
    itemsIndexed(mine, key = { _, r -> "m${r.id}" }) { _, r -> ResultRow(r.title, savedFoodDetail(r)) { onPick(r) } }
}

/** Everyday foods with plain names. [from] and [to] split the full list around other sections. */
internal fun LazyListScope.everydayFoods(lookup: FoodLookup, from: Int = 0, to: Int = Int.MAX_VALUE) {
    val list = lookup.matches.everyday.drop(from).take(to - from)
    if (list.isEmpty()) return
    item(key = "h-everyday$from") {
        SectionLabel(
            when {
                lookup.query.isNotBlank() -> "Foods"
                from == 0 -> "Easy snacks and foods"
                else -> "More easy foods"
            },
        )
    }
    itemsIndexed(list, key = { i, _ -> "e${from + i}" }) { _, hit -> HitRow(hit) { lookup.picked = Picked.Hit(hit) } }
}

/** The rest of the USDA list, packaged foods on request, and hand entry. */
internal fun LazyListScope.moreFoods(lookup: FoodLookup) {
    val more = lookup.matches.more
    val q = lookup.query.trim()
    if (lookup.matches.listProblem) {
        item(key = "problem") {
            Text(
                "The built-in food list couldn't be read. You can still search packaged foods, scan a barcode or enter a food by hand.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
    if (more.isNotEmpty()) {
        item(key = "h-more") { SectionLabel("More foods · USDA") }
        itemsIndexed(more, key = { i, _ -> "u$i" }) { _, hit -> HitRow(hit) { lookup.picked = Picked.Hit(hit) } }
    }
    if (q.length >= 2 && lookup.packaged == null) {
        item(key = "packaged-search") {
            TextButton(onClick = { lookup.searchPackaged() }, enabled = !lookup.busy) {
                Text(if (lookup.busy) "Searching…" else "Search packaged and brand-name foods for \"$q\"")
            }
        }
    }
    val packaged = lookup.packaged.orEmpty()
    if (packaged.isNotEmpty()) {
        item(key = "h-packaged") { SectionLabel("Packaged foods · USDA and Open Food Facts") }
        itemsIndexed(packaged, key = { i, _ -> "o$i" }) { _, hit -> HitRow(hit) { lookup.picked = Picked.Hit(hit) } }
    }
}

// ---------- The form ----------

enum class FoodFormMode { SAVE, LOG, PLAN, INGREDIENT }

/** What was chosen on the form. [info] is null for something already saved. */
data class FoodChoice(val name: String, val info: FoodInfo?, val category: String, val slot: Slot, val amount: Double)

internal fun slotNow(): Slot {
    val t = LocalTime.now()
    return when {
        t.isBefore(LocalTime.of(10, 30)) -> Slot.BREAKFAST
        t.isBefore(LocalTime.of(14, 30)) -> Slot.LUNCH
        t.isBefore(LocalTime.of(17, 0)) -> Slot.SNACK
        t.isBefore(LocalTime.of(21, 0)) -> Slot.DINNER
        else -> Slot.SNACK
    }
}

/**
 * Details for one food: name, portion and nutrition; for hand entry, the label numbers.
 * SAVE asks for a category, LOG for the meal and how much was eaten, PLAN for how many to plan, INGREDIENT for nothing more.
 */
@Composable
internal fun FoodForm(
    vm: AppViewModel,
    picked: Picked,
    mode: FoodFormMode,
    actionLabel: String,
    onDone: (FoodChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hit = (picked as? Picked.Hit)?.hit
    val saved = (picked as? Picked.Saved)?.recipe
    val manual = picked as? Picked.Manual
    var name by remember(picked) { mutableStateOf(hit?.name ?: saved?.title ?: "") }
    var portionIndex by remember(picked) { mutableIntStateOf(hit?.info?.portionIndex ?: 0) }
    var category by remember(picked) { mutableStateOf(saved?.categoryOrDefault ?: hit?.category ?: Categories.SNACK) }
    var slot by remember(picked) { mutableStateOf(slotNow()) }
    var amount by remember(picked) { mutableDoubleStateOf(1.0) }
    var count by remember(picked) { mutableIntStateOf(1) }
    // Hand entry
    var portionLabel by remember(picked) { mutableStateOf("1 serving") }
    var brand by remember(picked) { mutableStateOf("") }
    var cal by remember(picked) { mutableStateOf("") }
    var protein by remember(picked) { mutableStateOf("") }
    var carbs by remember(picked) { mutableStateOf("") }
    var fat by remember(picked) { mutableStateOf("") }
    var saving by remember(picked) { mutableStateOf(false) }

    val info: FoodInfo? = when {
        hit != null -> hit.info.copy(portionIndex = portionIndex)
        manual != null -> FoodInfo(
            source = FoodInfo.SOURCE_MANUAL,
            ref = manual.barcode,
            brand = brand.trim().ifBlank { null },
            perPortion = Nutrients(cal.toDoubleOrNull(), protein.toDoubleOrNull(), carbs.toDoubleOrNull(), fat.toDoubleOrNull()),
            portions = listOf(Portion(portionLabel.trim().ifBlank { "1 serving" }, null)),
        )
        else -> null
    }
    val n: Nutrients? = info?.nutrientsFor() ?: saved?.let { Nutrients(it.calories, it.protein, it.carbs, it.fat) }
    val canSave = !saving && name.isNotBlank() && (manual == null || cal.toDoubleOrNull() != null)
    val eatingOut = hit?.info?.source == FoodInfo.SOURCE_RESTAURANT || saved?.isRestaurant == true
    // A restaurant portion names what comes with it ("with fries, coleslaw"), so check that too.
    val issues = remember(name, saved, hit) {
        vm.dietIssues(name, saved?.ingredients.orEmpty() + listOfNotNull(hit?.info?.portion?.label?.takeIf { eatingOut }))
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (saved != null) {
            Text(saved.title, style = MaterialTheme.typography.titleLarge)
            Text("1 serving: ${saved.servingLabel}", style = MaterialTheme.typography.bodyMedium)
        } else if (eatingOut) {
            Text(name, style = MaterialTheme.typography.titleLarge)
        } else {
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(120) },
                label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
            )
        }
        if (n != null && manual == null) {
            Text(
                listOfNotNull(
                    n.calories?.let { "${it.whole()} cal" }, n.protein?.let { "${it.whole()} g protein" },
                    n.carbs?.let { "${it.whole()} g carbs" }, n.fat?.let { "${it.whole()} g fat" },
                ).joinToString(" · ").ifBlank { "No nutrition listed" },
                style = MaterialTheme.typography.titleMedium,
            )
            if (hit != null && eatingOut) {
                Text(
                    listOfNotNull(
                        hit.info.portion.label, n.fiber?.let { "${it.whole()} g fiber" }, n.sugar?.let { "${it.whole()} g sugar" },
                        n.sodium?.let { "${"%,d".format(it.whole())} mg sodium" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        DietWarnings(issues, anyoneHasLists = true)
        if (hit != null && hit.info.portions.size > 1) {
            Text("Portion", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                hit.info.portions.forEachIndexed { i, p ->
                    FilterChip(selected = i == portionIndex, onClick = { portionIndex = i }, label = { Text(FoodRecipes.portionText(p)) })
                }
            }
        }
        if (manual != null) {
            if (manual.barcode != null) Text("Barcode ${manual.barcode}", style = MaterialTheme.typography.bodySmall)
            Text("From the nutrition label, for one portion:", style = MaterialTheme.typography.labelLarge)
            LabeledField("Portion (e.g. 1 bar, 1 cup, 28 g)", portionLabel) { portionLabel = it.take(60) }
            LabeledField("Brand (optional)", brand) { brand = it.take(60) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabeledField("Calories", cal, Modifier.weight(1f), number = true) { cal = it }
                LabeledField("Protein g", protein, Modifier.weight(1f), number = true) { protein = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabeledField("Carbs g", carbs, Modifier.weight(1f), number = true) { carbs = it }
                LabeledField("Fat g", fat, Modifier.weight(1f), number = true) { fat = it }
            }
        }
        when (mode) {
            FoodFormMode.SAVE -> if (saved == null) {
                Text("Category", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Categories.all.forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) }) }
                }
            }
            FoodFormMode.INGREDIENT -> Unit
            FoodFormMode.LOG -> {
                Text("Which meal?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Slot.entries.forEach { s -> FilterChip(selected = slot == s, onClick = { slot = s }, label = { Text(s.label) }) }
                }
                Text("How much?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.5, 1.0, 1.5, 2.0, 3.0).forEach { a ->
                        FilterChip(selected = amount == a, onClick = { amount = a }, label = { Text("${Intake.servingsLabel(a)}×") })
                    }
                }
            }
            FoodFormMode.PLAN -> Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("How many?", style = MaterialTheme.typography.labelLarge)
                    Text(
                        if (eatingOut) "One for each person having it. Restaurant food stays off the grocery list."
                        else "One for each person having it. This is what goes on the grocery list.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Stepper(value = count, onChange = { count = it })
            }
        }
        hit?.let { h ->
            Text(
                when (h.info.source) {
                    FoodInfo.SOURCE_RESTAURANT ->
                        "Numbers published by ${h.info.brand} (${h.detail}). Allergens aren't included, so check with the restaurant."
                    FoodInfo.SOURCE_OFF ->
                        "Nutrition from ${h.info.sourceLabel}${h.info.brand?.let { " · $it" } ?: ""}. Community-entered; check it against the label."
                    else -> "Nutrition from ${h.info.sourceLabel}${h.info.brand?.let { " · $it" } ?: ""}."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(
            onClick = {
                saving = true
                onDone(FoodChoice(name.trim(), info, category, slot, if (mode == FoodFormMode.PLAN) count.toDouble() else amount))
            },
            enabled = canSave,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) { Text(actionLabel) }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun LabeledField(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), number: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(if (number) v.filter { it.isDigit() || it == '.' }.take(7) else v) },
        label = { Text(label) },
        singleLine = true,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
    )
}
