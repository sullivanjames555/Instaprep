@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.instaprep.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import com.instaprep.app.domain.CalorieFinding
import com.instaprep.app.domain.DietCheck
import com.instaprep.app.domain.ListedNutrition
import com.instaprep.app.domain.Nutrients
import com.instaprep.app.domain.RecipeNutrition
import com.instaprep.app.ui.components.CalorieNote
import com.instaprep.app.ui.components.DietWarnings
import com.instaprep.app.data.Categories
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.ui.components.PhotoButtons
import com.instaprep.app.ui.components.RecipeImage
import com.instaprep.app.ui.components.rememberPhotoPicker
import com.instaprep.app.ui.components.toLines
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun EditRecipeScreen(vm: AppViewModel, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val start = vm.editTarget ?: RecipeEntity(title = "")
    val isNew = start.id == 0L
    val scope = rememberCoroutineScope()

    var title by remember(start) { mutableStateOf(start.title) }
    var sourceUrl by remember(start) { mutableStateOf(start.sourceUrl.orEmpty()) }
    var category by remember(start) { mutableStateOf(start.categoryOrDefault) }
    var tags by remember(start) { mutableStateOf(start.tags.orEmpty()) }
    var servings by remember(start) { mutableStateOf(start.servings.toString()) }
    var prep by remember(start) { mutableStateOf(start.prepMinutes?.toString().orEmpty()) }
    var cook by remember(start) { mutableStateOf(start.cookMinutes?.toString().orEmpty()) }
    var servingSize by remember(start) { mutableStateOf(start.servingSize.orEmpty()) }
    var calories by remember(start) { mutableStateOf(start.calories?.let { numberText(it) }.orEmpty()) }
    var protein by remember(start) { mutableStateOf(start.protein?.let { numberText(it) }.orEmpty()) }
    var carbs by remember(start) { mutableStateOf(start.carbs?.let { numberText(it) }.orEmpty()) }
    var fat by remember(start) { mutableStateOf(start.fat?.let { numberText(it) }.orEmpty()) }
    var ingredients by remember(start) { mutableStateOf(start.ingredients.joinToString("\n")) }
    var steps by remember(start) { mutableStateOf(start.steps.joinToString("\n")) }
    var notes by remember(start) { mutableStateOf(start.notes) }
    var imagePath by remember(start) { mutableStateOf(start.imagePath) }
    // While the four numbers are InstaPrep's estimate: what the recipe listed, and the texts the estimate filled in.
    var listedNutrition by remember(start) { mutableStateOf(start.listedNutrition) }
    var estimateTexts by remember(start) { mutableStateOf(if (start.isEstimated) listOf(calories, protein, carbs, fat) else null) }
    val estimateInUse = listedNutrition != null && estimateTexts == listOf(calories, protein, carbs, fat)
    val typed = Nutrients(calories.toDoubleOrNull(), protein.toDoubleOrNull(), carbs.toDoubleOrNull(), fat.toDoubleOrNull())
    val servingCount = servings.toIntOrNull()?.coerceAtLeast(1) ?: 1
    val finding by produceState<CalorieFinding?>(null, ingredients, servingCount, typed.calories, estimateInUse) {
        delay(300) // wait for a pause in the typing
        val lines = ingredients.toLines()
        val listed = if (estimateInUse) ListedNutrition.decode(listedNutrition)?.calories else typed.calories
        value = if (start.isFood || lines.isEmpty()) null else vm.checkCalories(lines, servingCount, listed)
    }
    fun fill(n: Nutrients) {
        calories = n.calories?.let { numberText(it) }.orEmpty()
        protein = n.protein?.let { numberText(it) }.orEmpty()
        carbs = n.carbs?.let { numberText(it) }.orEmpty()
        fat = n.fat?.let { numberText(it) }.orEmpty()
    }
    var saving by remember { mutableStateOf(false) }
    val members by vm.members.collectAsState()
    val dietIssues = remember(title, ingredients, members) {
        DietCheck.check(title, ingredients.toLines(), members)
    }
    val anyoneHasLists = members.any { !it.allergies.isNullOrBlank() || !it.dislikes.isNullOrBlank() }
    var photoError by remember { mutableStateOf<String?>(null) }

    // Photos picked here but not kept (replaced again, or the edit is abandoned) are deleted.
    val picker = rememberPhotoPicker(onError = { photoError = it }) { uri ->
        scope.launch {
            vm.storePhoto(uri).fold(
                {
                    if (imagePath != start.imagePath) vm.deleteImage(imagePath)
                    imagePath = it
                    photoError = null
                },
                { photoError = it.message ?: "Couldn't use that photo." },
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "Review recipe" else "Edit recipe") },
                navigationIcon = {
                    IconButton(onClick = {
                        if (isNew) vm.discardDraftImage(start)
                        if (imagePath != start.imagePath) vm.deleteImage(imagePath)
                        onBack()
                    }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    TextButton(
                        enabled = title.isNotBlank() && !saving,
                        onClick = {
                            saving = true
                            val updated = start.copy(
                                title = title.trim(),
                                sourceUrl = sourceUrl.trim().ifBlank { null },
                                sourceName = if (sourceUrl.isBlank()) null else start.sourceName,
                                category = category,
                                tags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ").ifBlank { null },
                                servings = servingCount,
                                prepMinutes = prep.toIntOrNull(),
                                cookMinutes = cook.toIntOrNull(),
                                servingSize = servingSize.trim().ifBlank { null },
                                calories = typed.calories,
                                protein = typed.protein,
                                carbs = typed.carbs,
                                fat = typed.fat,
                                // Numbers typed in by hand are yours, not an estimate.
                                listedNutrition = if (estimateInUse) listedNutrition else null,
                                ingredients = ingredients.toLines(),
                                steps = steps.toLines(),
                                notes = notes.trim(),
                                imagePath = imagePath,
                                imageSourceUrl = if (imagePath == start.imagePath) start.imageSourceUrl else null,
                            )
                            scope.launch {
                                // An estimate follows the ingredients and servings when those were changed.
                                val redo = updated.isEstimated &&
                                    (updated.ingredients != start.ingredients || updated.servings != start.servings)
                                val estimate = if (redo) vm.checkCalories(updated)?.estimate else null
                                onSaved(vm.save(if (estimate == null) updated else RecipeNutrition.withEstimate(updated, estimate)))
                            }
                        },
                    ) { Text("Save") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isNew && (start.ingredients.isNotEmpty() || start.steps.isNotEmpty())) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        "Imported. Check the details, fix anything that looks off, then tap Save. Fields the source didn't provide are left empty.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                RecipeImage(imagePath, title.ifBlank { "?" }, Modifier.size(96.dp).clip(RoundedCornerShape(18.dp)), maxSize = 300)
                Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (imagePath == null) "Add a photo of the dish" else "Photo", style = MaterialTheme.typography.labelLarge)
                    PhotoButtons(picker)
                    if (imagePath != null) TextButton(onClick = {
                        if (imagePath != start.imagePath) vm.deleteImage(imagePath)
                        imagePath = null
                    }) { Text("Remove photo") }
                }
            }
            photoError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            DietWarnings(dietIssues, anyoneHasLists, showAllClear = isNew)

            Field("Recipe name", title, { title = it })
            Text("Category", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Categories.all.forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) }) }
            }
            Field("Tags, separated by commas", tags, { tags = it })
            Field("Link to original (optional)", sourceUrl, { sourceUrl = it }, keyboard = KeyboardType.Uri)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("Servings", servings, { servings = it }, Modifier.weight(1f), KeyboardType.Number)
                Field("Prep min", prep, { prep = it }, Modifier.weight(1f), KeyboardType.Number)
                Field("Cook min", cook, { cook = it }, Modifier.weight(1f), KeyboardType.Number)
            }
            Field("Serving size, e.g. 1½ cups or 2 tacos (optional)", servingSize, { servingSize = it.take(80) })
            Text("Nutrition per serving", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("Calories", calories, { calories = it }, Modifier.weight(1f), KeyboardType.Decimal)
                Field("Protein g", protein, { protein = it }, Modifier.weight(1f), KeyboardType.Decimal)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("Carbs g", carbs, { carbs = it }, Modifier.weight(1f), KeyboardType.Decimal)
                Field("Fat g", fat, { fat = it }, Modifier.weight(1f), KeyboardType.Decimal)
            }
            finding?.let { f ->
                CalorieNote(
                    finding = f,
                    estimated = estimateInUse,
                    onUse = {
                        listedNutrition = ListedNutrition.encode(typed)
                        fill(RecipeNutrition.rounded(f.estimate))
                        estimateTexts = listOf(calories, protein, carbs, fat)
                    },
                    onUndo = {
                        ListedNutrition.decode(listedNutrition)?.let { fill(it) }
                        listedNutrition = null
                        estimateTexts = null
                    },
                )
            }
            Field("Ingredients (one per line)", ingredients, { ingredients = it }, minLines = 6)
            Field("Steps (one per line)", steps, { steps = it }, minLines = 6)
            Field("Notes", notes, { notes = it }, minLines = 3)
            androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboard: KeyboardType = KeyboardType.Text,
    minLines: Int = 1,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        label = { Text(label) },
        singleLine = minLines == 1,
        minLines = minLines,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        shape = RoundedCornerShape(14.dp),
    )
}

private fun numberText(value: Double): String = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
