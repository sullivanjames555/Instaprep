@file:OptIn(ExperimentalMaterial3Api::class)

package com.instaprep.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import com.instaprep.app.data.RecipeEntity
import kotlinx.coroutines.launch

@Composable
fun EditRecipeScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
) {
    val start = vm.editTarget ?: RecipeEntity(title = "")
    val isNew = start.id == 0L
    val scope = rememberCoroutineScope()

    var title by remember(start) { mutableStateOf(start.title) }
    var sourceUrl by remember(start) { mutableStateOf(start.sourceUrl.orEmpty()) }
    var servings by remember(start) { mutableStateOf(start.servings.toString()) }
    var prep by remember(start) { mutableStateOf(start.prepMinutes?.toString().orEmpty()) }
    var cook by remember(start) { mutableStateOf(start.cookMinutes?.toString().orEmpty()) }
    var calories by remember(start) { mutableStateOf(start.calories?.let { numberText(it) }.orEmpty()) }
    var protein by remember(start) { mutableStateOf(start.protein?.let { numberText(it) }.orEmpty()) }
    var carbs by remember(start) { mutableStateOf(start.carbs?.let { numberText(it) }.orEmpty()) }
    var fat by remember(start) { mutableStateOf(start.fat?.let { numberText(it) }.orEmpty()) }
    var ingredients by remember(start) { mutableStateOf(start.ingredients.joinToString("\n")) }
    var steps by remember(start) { mutableStateOf(start.steps.joinToString("\n")) }
    var notes by remember(start) { mutableStateOf(start.notes) }
    var saving by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "New recipe" else "Edit recipe", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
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
                                servings = servings.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                                prepMinutes = prep.toIntOrNull(),
                                cookMinutes = cook.toIntOrNull(),
                                calories = calories.toDoubleOrNull(),
                                protein = protein.toDoubleOrNull(),
                                carbs = carbs.toDoubleOrNull(),
                                fat = fat.toDoubleOrNull(),
                                ingredients = ingredients.toLines(),
                                steps = steps.toLines(),
                                notes = notes.trim(),
                            )
                            scope.launch {
                                val id = vm.save(updated)
                                onSaved(id)
                            }
                        },
                    ) { Text("Save") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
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
                        text = "Imported. Check the ingredients and steps, fix anything that looks off, then tap Save.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            Field("Recipe name", title, { title = it })
            Field("Link to original (optional)", sourceUrl, { sourceUrl = it }, keyboard = KeyboardType.Uri)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Servings", servings, { servings = it }, Modifier.weight(1f), KeyboardType.Number)
                Field("Prep min", prep, { prep = it }, Modifier.weight(1f), KeyboardType.Number)
                Field("Cook min", cook, { cook = it }, Modifier.weight(1f), KeyboardType.Number)
            }

            Text(
                "Nutrition per serving",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Calories", calories, { calories = it }, Modifier.weight(1f), KeyboardType.Decimal)
                Field("Protein g", protein, { protein = it }, Modifier.weight(1f), KeyboardType.Decimal)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Carbs g", carbs, { carbs = it }, Modifier.weight(1f), KeyboardType.Decimal)
                Field("Fat g", fat, { fat = it }, Modifier.weight(1f), KeyboardType.Decimal)
            }

            Field(
                label = "Ingredients (one per line)",
                value = ingredients,
                onChange = { ingredients = it },
                minLines = 6,
            )
            Field(
                label = "Steps (one per line)",
                value = steps,
                onChange = { steps = it },
                minLines = 6,
            )
            Field(
                label = "Notes",
                value = notes,
                onChange = { notes = it },
                minLines = 3,
            )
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

/** 39.0 -> "39", 15.6 -> "15.6" */
private fun numberText(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
