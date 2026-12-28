@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.instaprep.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.instaprep.app.AppViewModel
import com.instaprep.app.data.Categories
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.Slot
import com.instaprep.app.domain.FoodInfo
import com.instaprep.app.domain.FoodRecipes
import com.instaprep.app.domain.Intake
import com.instaprep.app.domain.Nutrients
import com.instaprep.app.domain.Portion
import com.instaprep.app.importer.FoodHit
import com.instaprep.app.ui.components.whole
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.LocalTime

/** What the food sheet is showing: a search hit, a hand-entered food, or something already saved (log mode). */
private sealed interface Picked {
    data class Hit(val hit: FoodHit) : Picked
    data class Manual(val barcode: String?) : Picked
    data class Saved(val recipe: RecipeEntity) : Picked
}

/**
 * Finds foods: your saved foods, the built-in USDA list (offline, as you type), packaged foods from
 * Open Food Facts (online, on request) and barcode scans. In [logMode] the pick is also checked off
 * as eaten today ("I just had an apple"); otherwise it's saved to your foods.
 */
@Composable
fun FoodSearchScreen(vm: AppViewModel, logMode: Boolean, onBack: () -> Unit, onOpenFood: (Long) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var mine by remember { mutableStateOf<List<RecipeEntity>>(emptyList()) }
    var common by remember { mutableStateOf<List<FoodHit>>(emptyList()) }
    var packaged by remember { mutableStateOf<List<FoodHit>?>(null) }
    var packagedFor by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<Picked?>(null) }
    val recipes by vm.recipes.collectAsState()
    val recipeMatches = remember(query, recipes, logMode) {
        if (!logMode || query.isBlank()) emptyList()
        else recipes.filter { !it.isFood && it.title.contains(query.trim(), ignoreCase = true) }.take(8)
    }

    LaunchedEffect(query) {
        delay(200)
        val (m, c) = vm.searchFoods(query)
        mine = m
        common = c
    }

    fun searchPackaged() {
        val q = query.trim()
        if (q.length < 2) return
        busy = true
        message = null
        scope.launch {
            vm.searchPackaged(q).fold(
                { packaged = it; packagedFor = q; if (it.isEmpty()) message = "No packaged foods found for \"$q\"." },
                { message = "Couldn't search packaged foods. Check your connection and try again in a minute." },
            )
            busy = false
        }
    }

    fun scan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8)
            .enableAutoZoom()
            .build()
        scope.launch {
            val code = try {
                GmsBarcodeScanning.getClient(context, options).startScan().await().rawValue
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (logMode) "Log what you ate" else "Add a food") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = { IconButton(onClick = { scan() }) { Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan a barcode") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; packaged = null; message = null },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search foods: apple, string cheese, yogurt…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { searchPackaged() }),
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { scan() }, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scan barcode")
                    }
                    OutlinedButton(onClick = { picked = Picked.Manual(null) }, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Enter by hand")
                    }
                }
                if (busy) Row(Modifier.padding(top = 10.dp)) { CircularProgressIndicator(Modifier.size(22.dp)) }
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
            }

            if (mine.isNotEmpty()) {
                item { SectionLabel("Your foods") }
                items(mine, key = { "m${it.id}" }) { r ->
                    ResultRow(r.title, listOfNotNull(r.servingSize, r.calories?.let { "${it.whole()} cal" }, r.protein?.let { "${it.whole()} g protein" }).joinToString(" · ")) {
                        if (logMode) picked = Picked.Saved(r) else onOpenFood(r.id)
                    }
                }
            }
            if (recipeMatches.isNotEmpty()) {
                item { SectionLabel("Your recipes") }
                items(recipeMatches, key = { "r${it.id}" }) { r ->
                    ResultRow(r.title, "1 serving: ${r.servingLabel}" + (r.calories?.let { " · ${it.whole()} cal" } ?: "")) { picked = Picked.Saved(r) }
                }
            }
            if (common.isNotEmpty()) {
                item { SectionLabel("Common foods · USDA") }
                items(common, key = { "u${it.info.ref}" }) { hit -> HitRow(hit) { picked = Picked.Hit(hit) } }
            }
            if (query.trim().length >= 2) {
                item {
                    TextButton(onClick = { searchPackaged() }, enabled = !busy) {
                        Text(if (packaged == null || packagedFor != query.trim()) "Search packaged foods for \"${query.trim()}\"" else "Search packaged foods again")
                    }
                }
            }
            packaged?.takeIf { it.isNotEmpty() }?.let { list ->
                item { SectionLabel("Packaged foods · USDA and Open Food Facts") }
                items(list, key = { "o${it.info.ref}${it.name}" }) { hit -> HitRow(hit) { picked = Picked.Hit(hit) } }
            }
            if (query.isBlank() && mine.isEmpty()) {
                item {
                    Text(
                        "Type a food to search about 7,400 common foods (built in, works offline). For brand-name " +
                            "snacks, search packaged foods or scan the barcode.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }
    }

    picked?.let { p ->
        FoodSheet(
            picked = p,
            logMode = logMode,
            onDismiss = { picked = null },
            onSave = { name, info, category, log ->
                scope.launch {
                    val id = when (p) {
                        is Picked.Saved -> p.recipe.id
                        else -> vm.saveFood(name, info!!, category)
                    }
                    if (log != null) {
                        vm.logEaten(id, log.first, log.second)
                        picked = null
                        onBack()
                    } else {
                        picked = null
                        message = "Saved \"$name\" to your foods."
                    }
                }
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
    )
}

@Composable
private fun ResultRow(title: String, detail: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail.isNotBlank()) {
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

@Composable
private fun HitRow(hit: FoodHit, onClick: () -> Unit) {
    val n = hit.perPortion
    val detail = listOfNotNull(
        FoodRecipes.portionText(hit.info.portion),
        n?.calories?.let { "${it.whole()} cal" },
        n?.protein?.let { "${it.whole()} g protein" },
        hit.detail.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    ResultRow(hit.name, detail, onClick)
}

private fun slotNow(): Slot {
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
 * Details for one food: name, portion and nutrition, category; for hand entry, the label numbers.
 * In log mode it also asks which meal and how much, then saves and checks it off.
 */
@Composable
private fun FoodSheet(
    picked: Picked,
    logMode: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, info: FoodInfo?, category: String, log: Pair<Slot, Double>?) -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hit = (picked as? Picked.Hit)?.hit
    val saved = (picked as? Picked.Saved)?.recipe
    val manual = picked as? Picked.Manual
    var name by remember { mutableStateOf(hit?.name ?: saved?.title ?: "") }
    var portionIndex by remember { mutableIntStateOf(hit?.info?.portionIndex ?: 0) }
    var category by remember { mutableStateOf(saved?.categoryOrDefault ?: Categories.SNACK) }
    var slot by remember { mutableStateOf(slotNow()) }
    var amount by remember { mutableStateOf(1.0) }
    // Hand entry
    var portionLabel by remember { mutableStateOf("1 serving") }
    var brand by remember { mutableStateOf("") }
    var cal by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var carbs by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }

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
    val canSave = name.isNotBlank() && (manual == null || cal.toDoubleOrNull() != null)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (saved != null) {
                Text(saved.title, style = MaterialTheme.typography.titleLarge)
                Text("1 serving: ${saved.servingLabel}", style = MaterialTheme.typography.bodyMedium)
            } else {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(120) },
                    label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                )
            }
            hit?.let { h ->
                Text(
                    "From ${h.info.sourceLabel}${h.info.brand?.let { " · $it" } ?: ""}" +
                        if (h.info.source == FoodInfo.SOURCE_OFF) ". Community-entered; check it against the label." else ".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (h.info.portions.size > 1) {
                    Text("Portion", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        h.info.portions.forEachIndexed { i, p ->
                            FilterChip(selected = i == portionIndex, onClick = { portionIndex = i }, label = { Text(FoodRecipes.portionText(p)) })
                        }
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
            if (n != null && manual == null) {
                Text(
                    listOfNotNull(
                        n.calories?.let { "${it.whole()} cal" }, n.protein?.let { "${it.whole()} g protein" },
                        n.carbs?.let { "${it.whole()} g carbs" }, n.fat?.let { "${it.whole()} g fat" },
                    ).joinToString(" · ").ifBlank { "No nutrition listed" },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (saved == null) {
                Text("Category", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Categories.all.forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) }) }
                }
            }
            if (logMode) {
                Text("Which meal?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Slot.entries.forEach { s -> FilterChip(selected = slot == s, onClick = { slot = s }, label = { Text(s.label) }) }
                }
                Text("How much?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.5, 1.0, 1.5, 2.0, 3.0).forEach { a ->
                        FilterChip(selected = amount == a, onClick = { amount = a }, label = { Text("${Intake.servingsLabel(a)}×") })
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { onSave(name.trim(), info, category, if (logMode) slot to amount else null) },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text(if (logMode) "Log as eaten today" else "Save to my foods") }
        }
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
